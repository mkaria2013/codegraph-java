package io.codegraph.java.publish;

/** The upload failed. The message never has the URL or the secret. */
public final class UploadRejectedException extends Exception {
    public UploadRejectedException(String message) { super(message); }
}
