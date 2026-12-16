package com.framenote.videos.application.port;

import java.io.IOException;

/** Almacenamiento de archivos de video. El adaptador local usa disco; podría ser S3 u otro servicio. */
public interface MediaStorage {
    void save(String key, MediaContent content) throws IOException;
    void delete(String key) throws IOException;
}
