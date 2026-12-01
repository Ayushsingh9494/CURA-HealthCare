package com.cura.triage.service;

import com.cura.audit.Audited;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.ConflictException;
import com.cura.common.exception.CuraException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.triage.dto.TriageDtos.AnswerRequest;
import com.cura.triage.dto.TriageDtos.ComplaintResponse;
import com.cura.triage.dto.TriageDtos.QuestionView;
import com.cura.triage.dto.TriageDtos.ResultView;
import com.cura.triage.dto.TriageDtos.SessionResponse;
import com.cura.triage.dto.TriageDtos.StartRequest;
import com.cura.triage.engine.TriageEngine;
import com.cura.triage.engine.TriageModel;
import com.cura.triage.entity.TriageSession;
import com.cura.triage.entity.TriageStatus;
import com.cura.triage.repository.TriageSessionRepository;
import com.cura.user.repository.UserRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

import static com.cura.triage.dto.TriageDtos.DISCLAIMER;

/**
 * AI-assisted triage interviews for patients, using the team-trained model ({@link TriageModel}) and the
 * interview logic in {@link TriageEngine}. Deterministic red-flag rules run before the model.
 *
 * <p>Only the urgency, a suggested specialty, any red flag, and the fixed disclaimer are ever returned; the
 * predicted condition is not. Answers are never written to logs.
 */
@Service
public class TriageService {

    private static final Logger log = LoggerFactory.getLogger(TriageService.class);
    static final String RESOURCE = "TRIAGE_SESSION";
    static final int COMPLAINT_LIST_SIZE = 30;
    private static final TypeReference<LinkedHashMap<String, Boolean>> ANSWERS = new TypeReference<>() {
    };

    private final TriageSessionRepository repository;
    private final UserRepository userRepository;
    private final TriageModel model;
    private final TriageEngine engine;
    private final ObjectMapper mapper;
    private final Clock clock;

    public TriageService(TriageSessionRepository repository, UserRepository userRepository, TriageModel model,
                         TriageEngine engine, ObjectMapper mapper, Clock clock) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.model = model;
        this.engine = engine;
        this.mapper = mapper;
        this.clock = clock;
    }

    /** The most common main complaints (up to 30), most common first. */
    public List<ComplaintResponse> complaints() {
        return model.complaints().values().stream()
                .sorted(Comparator.comparingDouble(TriageModel.Complaint::share).reversed())
                .limit(COMPLAINT_LIST_SIZE)
                .map(c -> new ComplaintResponse(c.code(), c.question()))
                .toList();
    }

    /**
     * Starts an interview and returns its first question.
     *
     * @throws CuraException if the complaint is not one the model knows (422)
     */
    @Transactional
    @Audited(action = "TRIAGE_START", resourceType = RESOURCE)
    public SessionResponse start(Long patientId, StartRequest request) {
        if (!model.complaints().containsKey(request.complaintCode())) {
            throw new CuraException("Unknown main complaint");
        }
        TriageSession s = new TriageSession();
        s.setPatient(userRepository.getReferenceById(patientId));
        s.setAge(request.age());
        s.setSex(request.sex());
        s.setComplaintCode(request.complaintCode());
        s.setModelVersion(model.version());
        LinkedHashMap<String, Boolean> answers = new LinkedHashMap<>();
        TriageEngine.Step step = engine.next(s.getAge(), s.getSex(), s.getComplaintCode(), answers);
        apply(s, answers, step);
        TriageSession saved = repository.save(s);
        log.info("Triage session {} started", saved.getId());
        return toResponse(saved, step);
    }

    /**
     * Records the answer to the current question and returns the next question or the result.
     *
     * @throws ResourceNotFoundException if the session does not exist
     * @throws AccessDeniedException     if it belongs to another patient
     * @throws CuraException             if the session is already completed (422)
     * @throws ConflictException         if {@code questionCode} is not the question currently asked (409)
     */
    @Transactional
    @Audited(action = "TRIAGE_ANSWER", resourceType = RESOURCE, idArg = 0)
    public SessionResponse answer(Long id, Long patientId, AnswerRequest request) {
        TriageSession s = repository.findByIdWithLock(id)
                .orElseThrow(() -> new ResourceNotFoundException("Triage session", id));
        requireOwner(s, patientId);
        if (s.getStatus() != TriageStatus.IN_PROGRESS) {
            throw new CuraException("This triage session is already completed");
        }
        LinkedHashMap<String, Boolean> answers = readAnswers(s);
        TriageEngine.Step current = engine.next(s.getAge(), s.getSex(), s.getComplaintCode(), answers);
        if (!(current instanceof TriageEngine.Question q) || !q.code().equals(request.questionCode())) {
            throw new ConflictException("That question is no longer the current one; reload the session");
        }
        answers.put(q.code(), request.answer());
        TriageEngine.Step step = engine.next(s.getAge(), s.getSex(), s.getComplaintCode(), answers);
        apply(s, answers, step);
        if (step instanceof TriageEngine.Result) {
            log.info("Triage session {} completed after {} answers", s.getId(), answers.size());
        }
        return toResponse(s, step);
    }

    /** One of the patient's own sessions, with its current question or result. */
    @Transactional(readOnly = true)
    @Audited(action = "TRIAGE_READ", resourceType = RESOURCE, idArg = 0)
    public SessionResponse get(Long id, Long patientId) {
        TriageSession s = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Triage session", id));
        requireOwner(s, patientId);
        return toResponse(s, currentStep(s));
    }

    /** The patient's 20 most recent sessions, newest first. */
    @Transactional(readOnly = true)
    public List<SessionResponse> list(Long patientId) {
        return repository.findByPatientIdOrderByCreatedAtDesc(patientId, PageRequest.of(0, 20)).stream()
                .map(s -> toResponse(s, currentStep(s))).toList();
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private void apply(TriageSession s, LinkedHashMap<String, Boolean> answers, TriageEngine.Step step) {
        s.setAnswers(writeAnswers(answers));
        if (step instanceof TriageEngine.Result r) {
            s.setStatus(TriageStatus.COMPLETED);
            s.setUrgency(r.urgency());
            s.setSpecialty(r.specialty());
            s.setRedFlagRule(r.redFlagRule() == null ? null : r.redFlagRule().id());
            s.setCompletedAt(Instant.now(clock));
        }
    }

    private TriageEngine.Step currentStep(TriageSession s) {
        if (s.getStatus() == TriageStatus.COMPLETED) {
            TriageModel.RedFlagRule rule = model.redFlagRules().stream()
                    .filter(r -> r.id().equals(s.getRedFlagRule())).findFirst().orElse(null);
            return new TriageEngine.Result(s.getUrgency(), s.getSpecialty(), rule);
        }
        return engine.next(s.getAge(), s.getSex(), s.getComplaintCode(), readAnswers(s));
    }

    private SessionResponse toResponse(TriageSession s, TriageEngine.Step step) {
        QuestionView question = null;
        ResultView result = null;
        if (step instanceof TriageEngine.Question q) {
            question = new QuestionView(q.code(), q.text(), q.number(), q.screening());
        } else if (step instanceof TriageEngine.Result r) {
            result = resultView(r, s.getModelVersion());
        }
        TriageModel.Complaint c = model.complaints().get(s.getComplaintCode());
        return new SessionResponse(s.getId(), s.getStatus().name(), s.getComplaintCode(),
                c == null ? null : c.question(), readAnswers(s).size(), question, result,
                s.getCreatedAt(), s.getCompletedAt());
    }

    static ResultView resultView(TriageEngine.Result r, String modelVersion) {
        String headline;
        String advice;
        switch (r.urgency()) {
            case "EMERGENCY" -> {
                headline = "Seek emergency care now";
                advice = "Call your local emergency number (112 in India) or go to the nearest emergency department. "
                        + "Do not wait for an appointment.";
            }
            case "URGENT" -> {
                headline = "See a doctor today";
                advice = "Get medical care today. If your symptoms get worse, seek emergency care.";
            }
            default -> {
                headline = "Book a doctor's appointment";
                advice = "See a doctor in the next few days. If your symptoms get worse or new symptoms appear, "
                        + "seek urgent care.";
            }
        }
        return new ResultView(r.urgency(), headline, advice, r.specialty(),
                r.redFlagRule() == null ? null : r.redFlagRule().message(), DISCLAIMER, modelVersion);
    }

    private static void requireOwner(TriageSession s, Long patientId) {
        if (!Objects.equals(s.getPatient().getId(), patientId)) {
            throw new AccessDeniedException("This triage session belongs to another patient");
        }
    }

    private LinkedHashMap<String, Boolean> readAnswers(TriageSession s) {
        try {
            return mapper.readValue(s.getAnswers(), ANSWERS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupt answers in triage session " + s.getId(), e);
        }
    }

    private String writeAnswers(LinkedHashMap<String, Boolean> answers) {
        try {
            return mapper.writeValueAsString(answers);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store answers", e);
        }
    }
}
