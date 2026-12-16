package com.framenote.videos.application.port;

import java.io.IOException;
import java.io.InputStream;

/** Archivo recibido, independiente del tipo que use el framework web. */
public interface MediaContent {
    long size();
    InputStream open() throws IOException;
}
