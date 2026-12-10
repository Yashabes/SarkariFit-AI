package com.sarkarifit.storage;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

public interface StorageService {

    void store(UUID key, InputStream source) throws IOException;

    InputStream open(UUID key) throws IOException;

    void delete(UUID key) throws IOException;
}
