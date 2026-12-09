package androidx.media3.common;

/** Java static constant and immutable format fields, matching the original import contract. */
public final class Format {
    public static final int NO_VALUE = -1;
    public final String sampleMimeType;
    public final int bitrate;
    public final int averageBitrate;
    public final int sampleRate;
    public Format(String sampleMimeType, int bitrate, int averageBitrate, int sampleRate) {
        this.sampleMimeType = sampleMimeType;
        this.bitrate = bitrate;
        this.averageBitrate = averageBitrate;
        this.sampleRate = sampleRate;
    }
}
