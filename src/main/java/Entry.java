/** A value and its absolute expiration time. */
final class Entry {
    final Object value;
    final long expiryTime;

    Entry(Object value, long expiryTime) {
        this.value = value;
        this.expiryTime = expiryTime;
    }
}
