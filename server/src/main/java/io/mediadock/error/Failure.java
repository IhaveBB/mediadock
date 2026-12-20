package io.mediadock.error;

public final class Failure extends RuntimeException {
    public enum Code {
        INVALID(400),
        DENIED(403),
        UNAUTHORIZED(401),
        UPSTREAM(502),
        LIMIT(413),
        TYPE(415),
        NO_MOTION(404),
        PROCESS(422),
        CODEC(503),
        STORAGE(507),
        INTERNAL(500),
        HTTP(400);

        public final int status;
        Code(int status) {
            this.status = status;
        }
    }

    public final Code code;

    public Failure(Code code) {
        super(code.name());
        this.code = code;
    }
}
