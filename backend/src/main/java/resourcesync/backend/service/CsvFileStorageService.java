
package resourcesync.backend.service;

import resourcesync.backend.config.FileStorageProperties;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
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
}
