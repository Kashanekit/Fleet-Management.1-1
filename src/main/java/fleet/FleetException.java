package fleet;

public abstract class FleetException extends RuntimeException {
    protected FleetException(String message) { super(message); }
    protected FleetException(String message, Throwable cause) { super(message, cause); }
}
