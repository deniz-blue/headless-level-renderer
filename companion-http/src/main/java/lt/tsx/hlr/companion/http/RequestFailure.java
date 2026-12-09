package lt.tsx.hlr.companion.http;

final class RequestFailure extends RuntimeException {
    private final int status;

    RequestFailure(String message) {
        this(400, message);
    }

    RequestFailure(int status, String message) {
        super(message, null, false, false);
        this.status = status;
    }

    int status() {
        return status;
    }
}
