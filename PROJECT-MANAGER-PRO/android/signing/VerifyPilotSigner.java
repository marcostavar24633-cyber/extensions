import com.android.apksig.ApkVerifier;
import java.io.File;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.HexFormat;
import java.util.List;

// Verify the actual APK with Android's verifier, not the human-readable CLI
// report. An APK signed for different platform versions must use the same pin.
class VerifyPilotSigner {
    private static void fail(int status, String message) {
        System.err.println("::error::" + message);
        System.exit(status);
    }

    private static void checkCertificate(X509Certificate certificate, String pin, String scheme) throws Exception {
        if (certificate == null) fail(4, "Missing APK signer certificate in " + scheme);
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
        if (!pin.equals(digest)) fail(3, "PILOT APK signer certificate differs from pin in " + scheme);
    }

    private static void checkCount(int count, String scheme) {
        if (count != 1) fail(4, "Unexpected APK signer count in " + scheme + ": " + count);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !args[1].matches("[0-9a-f]{64}")) {
            fail(2, "Verifier requires an APK and a valid pinned SHA-256.");
        }
        String pin = args[1];
        ApkVerifier.Result result = new ApkVerifier.Builder(new File(args[0])).build().verify();
        if (!result.isVerified()) fail(5, "Android verifier rejected the APK signature.");
        List<X509Certificate> signers = result.getSignerCertificates();
        checkCount(signers.size(), "verified APK");
        checkCertificate(signers.get(0), pin, "verified APK");

        // Also check each verified scheme. Do not silently accept a rotated
        // certificate or multiple signers in a different Android version range.
        if (result.isVerifiedUsingV1Scheme()) {
            var v1 = result.getV1SchemeSigners();
            checkCount(v1.size(), "v1");
            checkCertificate(v1.get(0).getCertificate(), pin, "v1");
        }
        if (result.isVerifiedUsingV2Scheme()) {
            var v2 = result.getV2SchemeSigners();
            checkCount(v2.size(), "v2");
            checkCertificate(v2.get(0).getCertificate(), pin, "v2");
        }
        if (result.isVerifiedUsingV3Scheme()) {
            var v3 = result.getV3SchemeSigners();
            checkCount(v3.size(), "v3");
            checkCertificate(v3.get(0).getCertificate(), pin, "v3");
        }
        if (result.isVerifiedUsingV31Scheme()) {
            var v31 = result.getV31SchemeSigners();
            checkCount(v31.size(), "v3.1");
            checkCertificate(v31.get(0).getCertificate(), pin, "v3.1");
        }
        System.out.println("PILOT APK verified: exactly one pinned signing identity.");
    }
}
