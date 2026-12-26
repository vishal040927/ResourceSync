
package resourcesync.backend.service;

import resourcesync.backend.config.FileStorageProperties;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

@Service
public class CsvFileStorageService {

    private final FileStorageProperties fileStorageProperties;

    public CsvFileStorageService(FileStorageProperties fileStorageProperties) {
        this.fileStorageProperties = fileStorageProperties;
    }

    public Path store(MultipartFile file) {

        try {
            Path uploadDirectory = Paths.get(
                    fileStorageProperties.getUploadDir()
            ).toAbsolutePath().normalize();

            Files.createDirectories(uploadDirectory);

            String storedFileName = UUID.randomUUID() + ".csv";

            Path destination = uploadDirectory
                    .resolve(storedFileName)
                    .normalize();

            if (!destination.startsWith(uploadDirectory)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid file storage path"
                );
            }

            // Copy the uploaded file without unsupported copy options.
            try (var inputStream = file.getInputStream()) {
                Files.copy(inputStream, destination);
            }

            return destination;

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not store the uploaded CSV file",
                    exception
            );
        }
    }

    public void delete(Path filePath) {

        try {
            if (filePath != null) {
                Files.deleteIfExists(filePath);
            }

        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not delete the stored CSV file",
                    exception
            );
        }
    }

    public String calculateSha256(MultipartFile file) {
        try (InputStream inputStream = file.getInputStream()) {
            return calculateSha256(inputStream);
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to calculate CSV file checksum",
                    exception
            );
        }
    }

    public String calculateSha256(Path filePath) {
        try (InputStream inputStream = Files.newInputStream(filePath)) {
            return calculateSha256(inputStream);
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to read stored CSV file for integrity verification"
            );
        }
    }

    public Path verifyStoredCsvFile(
            String storagePath,
            String expectedChecksum
    ) {
        if (storagePath == null || storagePath.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Uploaded CSV file could not be found"
            );
        }

        Path csvPath = Paths.get(storagePath).toAbsolutePath().normalize();
        if (!Files.exists(csvPath) || !Files.isRegularFile(csvPath)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Uploaded CSV file could not be found"
            );
        }

        if (expectedChecksum == null || expectedChecksum.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Stored file integrity checksum is missing for this import batch"
            );
        }

        String actualChecksum = calculateSha256(csvPath);
        String normalizedExpected =
                expectedChecksum.trim().toLowerCase(Locale.ROOT);

        boolean matched = MessageDigest.isEqual(
                actualChecksum.getBytes(StandardCharsets.UTF_8),
                normalizedExpected.getBytes(StandardCharsets.UTF_8)
        );

        if (!matched) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Uploaded CSV file integrity verification failed. "
                            + "Stored file contents do not match the uploaded checksum."
            );
        }

        return csvPath;
    }

    private String calculateSha256(InputStream inputStream)
            throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                digest.update(buffer, 0, bytesRead);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unable to initialize SHA-256 checksum verification",
                    exception
            );
        }
    }
}
