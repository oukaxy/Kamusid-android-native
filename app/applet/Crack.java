import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class Crack {
    public static byte[] hexToBytes(String hex) {
        int len = hex.length();
        byte[] data = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            data[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                    + Character.digit(hex.charAt(i + 1), 16));
        }
        return data;
    }

    public static void main(String[] args) {
        String saltHex = "493381fa7241779702983bbcbe739350";
        String ivHex = "09ba58c4931796887f03a896f1acac11";
        String verifierHex = "0208256d3c391927ac057508b5687d71b3e2551de7eca5093e841bd841226985";
        String expected = "KAMUS_VAULT_PROTECTED_2026";

        byte[] salt = hexToBytes(saltHex);
        byte[] iv = hexToBytes(ivHex);
        byte[] verifierTarget = hexToBytes(verifierHex);

        List<String> candidates = new ArrayList<>();
        String[] words = {
            "kamus", "kamus2026", "Kamus2026", "KAMUS2026", "Kamus", "KAMUS",
            "abadi", "adab", "afeksi", "anitya", "asmaraloka", "arunika", "atma",
            "amerta", "agrapana", "aksara", "alun", "anala", "bahtera", "baskara",
            "cakrawala", "cendekia", "derana", "harmoni", "gemintang", "lentera",
            "mahakarya", "persada", "saujana", "renjana", "swastamita", "samudra",
            "nirwana", "1234", "2026", "vault", "Vault", "VAULT", "kunci",
            "rahasia", "password", "admin", "123456", "0000", "1111", "7777",
            "8888", "9999", "kamusvault", "kamus_vault", "KAMUS_VAULT_PROTECTED_2026",
            "12345", "12345678", "password123", "secret", "secret123", "2024", "2025"
        };
        for (String w : words) candidates.add(w);

        for (int i = 0; i <= 9999; i++) {
            candidates.add(String.format("%04d", i));
        }

        AtomicBoolean found = new AtomicBoolean(false);

        System.out.println("Starting parallel crack across " + candidates.size() + " candidates...");
        long startTime = System.currentTimeMillis();

        candidates.parallelStream().forEach(pwd -> {
            if (found.get()) return;
            try {
                SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
                PBEKeySpec spec = new PBEKeySpec(pwd.toCharArray(), salt, 10000, 256);
                byte[] keyBytes = skf.generateSecret(spec).getEncoded();
                SecretKeySpec secretKey = new SecretKeySpec(keyBytes, "AES");

                Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
                cipher.init(Cipher.DECRYPT_MODE, secretKey, new IvParameterSpec(iv));
                byte[] decrypted = cipher.doFinal(verifierTarget);
                String decStr = new String(decrypted, StandardCharsets.UTF_8);

                if (decStr.equals(expected)) {
                    if (found.compareAndSet(false, true)) {
                        long duration = System.currentTimeMillis() - startTime;
                        System.out.println("FOUND PASSWORD: " + pwd + " (in " + duration + "ms)");
                    }
                }
            } catch (Exception e) {
                // ignore
            }
        });

        if (!found.get()) {
            System.out.println("Password not found.");
        }
    }
}
