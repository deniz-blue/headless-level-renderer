package lt.tsx.headlessmc.http;

public final class RequestFailure extends RuntimeException {
    private final int status;

    public RequestFailure(String message) {
        this(400, message);
    }

    public RequestFailure(int status, String message) {
        super(message, null, false, false);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
