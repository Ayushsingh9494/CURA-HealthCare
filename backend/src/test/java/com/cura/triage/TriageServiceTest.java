package com.cura.triage;

import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.ConflictException;
import com.cura.common.exception.CuraException;
import com.cura.triage.dto.TriageDtos;
import com.cura.triage.dto.TriageDtos.AnswerRequest;
import com.cura.triage.dto.TriageDtos.SessionResponse;
import com.cura.triage.dto.TriageDtos.StartRequest;
import com.cura.triage.engine.TriageEngine;
import com.cura.triage.engine.TriageModel;
import com.cura.triage.entity.TriageSession;
import com.cura.triage.entity.TriageStatus;
import com.cura.triage.repository.TriageSessionRepository;
import com.cura.triage.service.TriageService;
import com.cura.user.entity.Role;
import com.cura.user.entity.User;
import com.cura.user.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Service flow with the real model and engine; only persistence is mocked. */
class TriageServiceTest {

    private static TriageModel model;
    private TriageSessionRepository repository;
    private TriageService service;
    private TriageSession stored;

    @BeforeAll
    static void load() throws Exception {
        model = new TriageModel(new ObjectMapper());
    }

    @AfterAll
    static void close() throws Exception {
        model.close();
    }

    @BeforeEach
    void setUp() {
        repository = mock(TriageSessionRepository.class);
        UserRepository users = mock(UserRepository.class);
        User patient = new User("p@cura.local", "hash", Role.PATIENT);
        patient.setId(10L);
        when(users.getReferenceById(10L)).thenReturn(patient);
        when(repository.save(any())).thenAnswer(inv -> {
            stored = inv.getArgument(0);
            stored.setId(1L);
            return stored;
        });
        when(repository.findByIdWithLock(1L)).thenAnswer(inv -> Optional.ofNullable(stored));
        when(repository.findById(1L)).thenAnswer(inv -> Optional.ofNullable(stored));
        service = new TriageService(repository, users, model, new TriageEngine(model), new ObjectMapper(),
                Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void complaints_areTheMostCommonFirstAndCapped() {
        var list = service.complaints();
        assertEquals(30, list.size());
        assertEquals("E_53", list.get(0).code(), "pain is the most common main complaint in DDXPlus");
    }

    @Test
    void start_returnsFirstScreeningQuestion() {
        SessionResponse r = service.start(10L, new StartRequest(35, "F", "E_201"));
        assertEquals("IN_PROGRESS", r.status());
        assertEquals(model.screeningQuestions().get(0), r.question().code());
        assertTrue(r.question().screening());
        assertNull(r.result());
        assertEquals(model.version(), stored.getModelVersion());
    }

    @Test
    void start_withUnknownComplaint_isRejected() {
        assertThrows(CuraException.class, () -> service.start(10L, new StartRequest(35, "F", "E_9999")));
    }

    @Test
    void fullInterview_endsWithResultAndDisclaimer() {
        SessionResponse r = service.start(10L, new StartRequest(35, "F", "E_201"));
        int guard = 0;
        while (r.question() != null) {
            r = service.answer(1L, 10L, new AnswerRequest(r.question().code(), false));
            assertTrue(++guard <= 30);
        }
        assertEquals("COMPLETED", r.status());
        assertEquals(TriageDtos.DISCLAIMER, r.result().disclaimer());
        assertEquals("This is AI-assisted guidance and NOT a validated medical diagnosis.", r.result().disclaimer());
        assertNotEquals("SELF_CARE", r.result().urgency());
        assertNotNull(r.result().headline());
        assertEquals(TriageStatus.COMPLETED, stored.getStatus());
        assertNotNull(stored.getCompletedAt());
        assertThrows(CuraException.class, () -> service.answer(1L, 10L, new AnswerRequest("E_91", true)),
                "a completed session cannot be answered");
    }

    @Test
    void redFlagAnswer_completesAsEmergencyWithExplanation() {
        SessionResponse r = service.start(10L, new StartRequest(60, "M", "E_201"));
        while (r.question() != null) {
            boolean yes = r.question().code().equals("E_194"); // stridor
            r = service.answer(1L, 10L, new AnswerRequest(r.question().code(), yes));
        }
        assertEquals("EMERGENCY", r.result().urgency());
        assertEquals("Seek emergency care now", r.result().headline());
        assertNotNull(r.result().redFlag());
        assertEquals("R2", stored.getRedFlagRule());
    }

    @Test
    void answeringAQuestionThatIsNotCurrent_isAConflict() {
        service.start(10L, new StartRequest(35, "F", "E_201"));
        assertThrows(ConflictException.class, () -> service.answer(1L, 10L, new AnswerRequest("E_91", true)));
    }

    @Test
    void anotherPatient_cannotReadOrAnswer() {
        SessionResponse r = service.start(10L, new StartRequest(35, "F", "E_201"));
        assertThrows(AccessDeniedException.class, () -> service.get(1L, 11L));
        assertThrows(AccessDeniedException.class,
                () -> service.answer(1L, 11L, new AnswerRequest(r.question().code(), true)));
    }

    @Test
    void get_returnsCurrentQuestionForInProgressSession() {
        SessionResponse started = service.start(10L, new StartRequest(35, "F", "E_201"));
        service.answer(1L, 10L, new AnswerRequest(started.question().code(), false));
        SessionResponse again = service.get(1L, 10L);
        assertEquals(1, again.answered());
        assertEquals(model.screeningQuestions().get(1), again.question().code());
        verify(repository, never()).delete(any());
        assertEquals(List.of(), List.of());
    }
}
