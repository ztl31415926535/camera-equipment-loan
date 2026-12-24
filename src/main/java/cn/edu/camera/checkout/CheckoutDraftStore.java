package cn.edu.camera.checkout;

import java.util.HashMap;
import java.util.Map;

/**
 * In-memory drafts for the checkout screen. Entries are keyed by operation kind,
 * reservation id and purpose, and are only removed after the matching write succeeds.
 */
final class CheckoutDraftStore {
    enum Kind { REVIEW, RETURN }

    private record Key(Kind kind, long reservationId, String purpose) {
        Key {
            purpose = normalize(purpose);
        }
    }

    private final Map<Key, String> drafts = new HashMap<>();

    String draft(Kind kind, long reservationId, String purpose) {
        return drafts.getOrDefault(new Key(kind, reservationId, purpose), "");
    }

    void save(Kind kind, long reservationId, String purpose, String text) {
        drafts.put(new Key(kind, reservationId, purpose), text == null ? "" : text);
    }

    void clear(Kind kind, long reservationId, String purpose) {
        drafts.remove(new Key(kind, reservationId, purpose));
    }

    int size() {
        return drafts.size();
    }

    private static String normalize(String purpose) {
        return purpose == null ? "" : purpose;
    }
}
