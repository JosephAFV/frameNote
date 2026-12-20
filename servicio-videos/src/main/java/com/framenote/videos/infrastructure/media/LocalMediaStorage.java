package com.framenote.videos.infrastructure.media;

import com.framenote.videos.application.port.MediaContent;
import com.framenote.videos.application.port.MediaStorage;
import com.framenote.videos.config.VideosProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/** Guarda los videos en una carpeta local (volumen de Docker). */
@Component
public class LocalMediaStorage implements MediaStorage {
    private final Path root;

    public LocalMediaStorage(VideosProperties properties) {
        this.root = Paths.get(properties.media().dir()).toAbsolutePath().normalize();
    }

    @Override
    public void save(String key, MediaContent content) throws IOException {
        Files.createDirectories(root);
        Path target = resolve(key);
        Path temporary = root.resolve(key + ".part");
        try (InputStream in = content.open()) {
            Files.copy(in, temporary, StandardCopyOption.REPLACE_EXISTING);
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    @Override
    public void delete(String key) throws IOException {
        Files.deleteIfExists(resolve(key));
    }

    /** Recurso para servir el archivo con soporte de rangos HTTP (lo usa la capa api). */
    public Resource resource(String key) {
        return new FileSystemResource(resolve(key));
    }

    Path pathOf(String key) {
        return resolve(key);
    }

    private Path resolve(String key) {
        Path target = root.resolve(key).normalize();
        if (!target.startsWith(root) || target.equals(root)) throw new IllegalArgumentException("Ruta de medio inválida");
        return target;
    }
}
