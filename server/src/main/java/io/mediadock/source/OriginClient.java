package io.mediadock.source;

import java.nio.file.Path;

public interface OriginClient {
    void download(Origin origin, Path destination);
}
