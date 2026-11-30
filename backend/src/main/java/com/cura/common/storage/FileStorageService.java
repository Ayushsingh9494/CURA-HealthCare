package com.cura.common.storage;

import org.springframework.core.io.Resource;

import java.io.InputStream;

/**
 * Storage for uploaded binary files, addressed by an opaque storage key.
 *
 * <p>Callers never pass client-supplied paths: the implementation generates the file name.
 * The local-disk implementation is used for the prototype (DL-02); an S3/MinIO implementation
 * can replace it without touching callers.
 */
public interface FileStorageService {

    /**
     * Stores a file under {@code directory} with a generated unique name.
     *
     * @param content   file bytes (not closed by this method)
     * @param directory logical folder, e.g. {@code records/12}; must be relative and contain no {@code ..}
     * @param extension file extension without the dot, e.g. {@code pdf}
     * @return the storage key to persist, e.g. {@code records/12/5f0c...e1.pdf}
     */
    String store(InputStream content, String directory, String extension);

    /**
     * Opens a stored file for reading.
     *
     * @throws com.cura.common.exception.ResourceNotFoundException if the key does not exist
     */
    Resource load(String key);

    /** Deletes a stored file if it exists (used to clean up after a failed save). */
    void delete(String key);
}
