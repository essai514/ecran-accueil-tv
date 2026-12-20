package ca.accueiltv.app;

import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;

import org.bouncycastle.asn1.ASN1EncodableVector;
import org.bouncycastle.asn1.ASN1Encoding;
import org.bouncycastle.asn1.ASN1Integer;
import org.bouncycastle.asn1.DERBitString;
import org.bouncycastle.asn1.DERNull;
import org.bouncycastle.asn1.DERSequence;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.asn1.x509.TBSCertificate;
import org.bouncycastle.asn1.x509.Time;
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Collections;
import java.util.Date;
import java.util.concurrent.TimeUnit;

import io.github.muntashirakon.adb.AbsAdbConnectionManager;
import io.github.muntashirakon.adb.AdbStream;

/**
 * Connexion ADB de la clé vers elle-même (débogage sans fil), avec une clé
 * cryptographique propre à cette appli, gardée dans son dossier privé.
 */
final class AdbManager extends AbsAdbConnectionManager {
    private static AdbManager instance;

    static synchronized AdbManager get(Context c) throws Exception {
        if (instance == null) instance = new AdbManager(c.getApplicationContext());
        return instance;
    }

    private final PrivateKey privateKey;
    private final Certificate certificate;

    private AdbManager(Context c) throws Exception {
        setApi(Build.VERSION.SDK_INT);
        setTimeout(30, TimeUnit.SECONDS);
        File keyFile = new File(c.getFilesDir(), "adb.key");
        File certFile = new File(c.getFilesDir(), "adb.crt");
        PrivateKey k = null;
        Certificate ce = null;
        if (keyFile.exists() && certFile.exists()) {
            try {
                k = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(readAll(keyFile)));
                ce = CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(readAll(certFile)));
            } catch (Exception e) {
                k = null;
                ce = null;
            }
        }
        if (k == null || ce == null) {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048, new SecureRandom());
            java.security.KeyPair kp = gen.generateKeyPair();
            k = kp.getPrivate();
            ce = selfSigned(kp);
            write(keyFile, k.getEncoded());
            write(certFile, ce.getEncoded());
        }
        privateKey = k;
        certificate = ce;
    }

    @NonNull
    @Override
    protected PrivateKey getPrivateKey() {
        return privateKey;
    }

    @NonNull
    @Override
    protected Certificate getCertificate() {
        return certificate;
    }

    @NonNull
    @Override
    protected String getDeviceName() {
        return "AccueilNature";
    }

    /** Se connecte au débogage de la clé si ce n'est pas déjà fait. */
    synchronized void ensureConnected(Context c) throws Exception {
        if (isConnected()) return;
        Exception last = null;
        try {
            // Débogage sans fil : port trouvé automatiquement sur le réseau local
            if (autoConnect(c.getApplicationContext(), 8000) || isConnected()) return;
        } catch (Exception e) {
            last = e;
            describe(e);
            disconnectQuietly();
        }
        // Ancien « débogage réseau » sur le port 5555
        String[] hosts = {localIp(), "127.0.0.1"};
        for (String host : hosts) {
            if (host == null) continue;
            try {
                if (connect(host, 5555) || isConnected()) return;
            } catch (Exception e) {
                last = e;
                describe(e);
                disconnectQuietly();
            }
        }
        throw new Exception("Connexion au débogage impossible. Vérifie que « Débogage sans fil » est activé "
                + "dans les options pour les développeurs, et que l'association est faite."
                + (last != null ? " (" + describe(last) + ")" : ""));
    }

    /** Associe l'appli au débogage sans fil avec le port et le code affichés sur la télé. */
    synchronized void pairWith(int port, String code) throws Exception {
        Exception last = null;
        String[] hosts = {localIp(), "127.0.0.1"};
        for (String host : hosts) {
            if (host == null) continue;
            try {
                pair(host, port, code);
                return;
            } catch (Exception e) {
                last = e;
            }
        }
        throw last != null ? last : new Exception("Aucune adresse réseau trouvée");
    }

    /** Lance une commande shell sur la clé et renvoie sa sortie. */
    String exec(String cmd) throws Exception {
        AdbStream s = openStream("shell:" + cmd);
        InputStream in = s.openInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        try {
            int n;
            while ((n = in.read(buf)) != -1) bo.write(buf, 0, n);
        } catch (IOException e) {
            if (!s.isClosed()) throw e;
        } finally {
            try {
                s.close();
            } catch (Exception ignored) {
            }
        }
        return bo.toString("UTF-8").trim();
    }

    /** Résumé lisible d'une erreur, cause d'origine comprise. */
    static String describe(Throwable t) {
        Throwable root = t;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        String msg = root.getClass().getSimpleName() + (root.getMessage() != null ? " : " + root.getMessage() : "");
        android.util.Log.w("AccueilNature", "Erreur ADB", t);
        return msg;
    }

    void disconnectQuietly() {
        try {
            disconnect();
        } catch (Exception ignored) {
        }
    }

    static String localIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static Certificate selfSigned(java.security.KeyPair kp) throws Exception {
        long now = System.currentTimeMillis();
        X500Name name = new X500Name("CN=AccueilNature");
        AlgorithmIdentifier sigAlg = new AlgorithmIdentifier(PKCSObjectIdentifiers.sha256WithRSAEncryption, DERNull.INSTANCE);
        V3TBSCertificateGenerator gen = new V3TBSCertificateGenerator();
        gen.setSerialNumber(new ASN1Integer(BigInteger.valueOf(now)));
        gen.setIssuer(name);
        gen.setSubject(name);
        gen.setStartDate(new Time(new Date(now - 86400000L)));
        gen.setEndDate(new Time(new Date(now + 30L * 365L * 86400000L)));
        gen.setSignature(sigAlg);
        gen.setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(kp.getPublic().getEncoded()));
        TBSCertificate tbs = gen.generateTBSCertificate();

        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(kp.getPrivate());
        signer.update(tbs.getEncoded(ASN1Encoding.DER));
        byte[] sig = signer.sign();

        ASN1EncodableVector v = new ASN1EncodableVector();
        v.add(tbs);
        v.add(sigAlg);
        v.add(new DERBitString(sig));
        byte[] der = new DERSequence(v).getEncoded(ASN1Encoding.DER);
        return CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(der));
    }

    private static byte[] readAll(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) bo.write(buf, 0, n);
            return bo.toByteArray();
        }
    }

    private static void write(File f, byte[] data) throws IOException {
        try (FileOutputStream os = new FileOutputStream(f)) {
            os.write(data);
        }
    }
}
