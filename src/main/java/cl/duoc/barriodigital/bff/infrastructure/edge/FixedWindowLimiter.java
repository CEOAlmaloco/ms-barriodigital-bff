package cl.duoc.barriodigital.bff.infrastructure.edge;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Contador por clave en ventanas fijas de un minuto. En memoria: el BFF corre en una sola instancia en el
 * laboratorio; con varias, el límite efectivo sería por instancia.
 */
public class FixedWindowLimiter {

    private static final long WINDOW_MILLIS = 60_000L;

    /** Resultado de un intento: si pasa y, si no, cuántos segundos faltan para la próxima ventana. */
    public record Decision(boolean allowed, long retryAfterSeconds) {
    }

    private record Window(long start, int count) {
    }

    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public FixedWindowLimiter(Clock clock) {
        this.clock = clock;
    }

    public Decision tryAcquire(String key, int limit) {
        long now = clock.millis();
        long windowStart = now - (now % WINDOW_MILLIS);
        Window current = windows.merge(key, new Window(windowStart, 1),
                (old, fresh) -> old.start() == fresh.start() ? new Window(old.start(), old.count() + 1) : fresh);
        if (windows.size() > 10_000) {
            windows.entrySet().removeIf(entry -> entry.getValue().start() < windowStart);
        }
        if (current.count() <= limit) {
            return new Decision(true, 0);
        }
        long retryMillis = windowStart + WINDOW_MILLIS - now;
        return new Decision(false, Math.max(1, (retryMillis + 999) / 1000));
    }
}