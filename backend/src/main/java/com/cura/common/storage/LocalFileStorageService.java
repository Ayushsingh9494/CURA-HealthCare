package com.cura.common.storage;

import com.cura.common.exception.CuraException;
import com.cura.common.exception.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Stores files on the local filesystem under {@code cura.file-storage.upload-dir}.
 *
 * <p>Every key is resolved against the root and normalised; anything that would escape the root
 * (path traversal) is rejected.
 */
@Service
public class LocalFileStorageService implements FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorageService.class);
    private static final Pattern SAFE_DIRECTORY = Pattern.compile("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*");
    private static final Pattern SAFE_EXTENSION = Pattern.compile("[a-z0-9]{1,10}");

    private final Path root;

    public LocalFileStorageService(@Value("${cura.file-storage.upload-dir:./uploads}") String uploadDir) {
        this.root = Paths.get(uploadDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create upload directory " + root, e);
        }
        log.info("File storage root: {}", root);
    }

    /** {@inheritDoc} */
    @Override
    public String store(InputStream content, String directory, String extension) {
        if (directory == null || !SAFE_DIRECTORY.matcher(directory).matches()) {
            throw new IllegalArgumentException("Invalid storage directory");
        }
        if (extension == null || !SAFE_EXTENSION.matcher(extension).matches()) {
            throw new IllegalArgumentException("Invalid file extension");
        }
        String key = directory + "/" + UUID.randomUUID() + "." + extension;
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new CuraException("Could not store file", e);
        }
        return key;
    }

    /** {@inheritDoc} */
    @Override
    public Resource load(String key) {
        Path path = resolve(key);
        if (!Files.isRegularFile(path)) {
            throw new ResourceNotFoundException("Stored file not found");
        }
        return new FileSystemResource(path);
    }

    /** {@inheritDoc} */
    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException e) {
            log.warn("Could not delete stored file {}", key);
        }
    }

    private Path resolve(String key) {
        Path path = root.resolve(key).normalize();
        if (!path.startsWith(root) || path.equals(root)) {
            throw new IllegalArgumentException("Storage key escapes the upload directory");
        }
        return path;
    }
}
