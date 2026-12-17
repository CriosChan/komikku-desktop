package android.content.pm;

/** Desktop version of API 28's SigningInfo: one signer, no rotation history. */
public final class SigningInfo {
    private final Signature[] signatures;

    public SigningInfo() {
        this(new Signature[0]);
    }

    public SigningInfo(Signature[] signatures) {
        this.signatures = signatures;
    }

    public boolean hasMultipleSigners() {
        return signatures.length > 1;
    }

    public boolean hasPastSigningCertificates() {
        return false;
    }

    public Signature[] getSigningCertificateHistory() {
        return signatures;
    }

    public Signature[] getApkContentsSigners() {
        return signatures;
    }
}
