package com.example.lotterysystem.benchmark;

import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.symmetric.AES;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * LOCAL BENCHMARK ONLY — DO NOT COMMIT
 * <p>
 * Reads DATA_AES_KEY from JVM System Property or OS environment variable,
 * then pre-encrypts synthetic winner_phone_number values using the exact same
 * algorithm as EncryptTypeHandler:
 * <pre>
 *   AES aes = SecureUtil.aes(DATA_AES_KEY.getBytes(UTF_8));
 *   String ciphertext = aes.encryptHex(plaintext);
 * </pre>
 * <p>
 * Outputs a complete seed-winning-records.generated.sql with all phone numbers
 * already encrypted, so that the benchmark data is fully compatible with the
 * production EncryptTypeHandler decryption path.
 * <p>
 * Usage:
 *   java -DJWT_SECRET=xxx -DDATA_AES_KEY=yyy \
 *        -cp ... \
 *        BenchmarkSqlGenerator [outputDir]
 */
public class BenchmarkSqlGenerator {

    private static final String KEY_ENV = "DATA_AES_KEY";
    private static final int TARGET_COUNT = 1000;
    private static final int FILLER_COUNT_PER_ACTIVITY = 1000;
    private static final int FILLER_ACTIVITY_COUNT = 9;
    private static final int TOTAL_COUNT = TARGET_COUNT + FILLER_COUNT_PER_ACTIVITY * FILLER_ACTIVITY_COUNT;

    private static final String BMK_ACTIVITY_NAME = "__BENCHMARK_REDIS_WINNING_RECORDS__";
    private static final String BMK_PRIZE_NAME = "__BENCHMARK_REDIS_PRIZE__";
    private static final String BMK_FILLER_PREFIX = "__BENCHMARK_REDIS_FILLER_";

    public static void main(String[] args) {
        String outputDir = args.length > 0 ? args[0] : "benchmark/generated";

        // --- 1. Load DATA_AES_KEY (identical to SecretProvider) ---
        String secret = System.getProperty(KEY_ENV);
        if (secret == null || secret.isBlank()) {
            secret = System.getenv(KEY_ENV);
        }
        if (secret == null || secret.isBlank()) {
            System.err.println("ERROR: DATA_AES_KEY not found in System.getProperty or System.getenv");
            System.exit(1);
        }
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length != 16 && keyBytes.length != 24 && keyBytes.length != 32) {
            System.err.println("ERROR: DATA_AES_KEY must be 16, 24, or 32 bytes (actual: " + keyBytes.length + ")");
            System.exit(1);
        }
        System.out.println("DATA_AES_KEY loaded (length=" + keyBytes.length + " bytes, key not shown)");

        // --- 2. Build AES cipher (identical to EncryptTypeHandler) ---
        AES aes = SecureUtil.aes(keyBytes);
        System.out.println("AES cipher initialized (algorithm=AES/CBC/PKCS5Padding via Hutool)");

        // --- 3. Encrypt all synthetic phone numbers ---
        List<String> targetPhoneCiphers = new ArrayList<>(TARGET_COUNT);
        for (int n = 1; n <= TARGET_COUNT; n++) {
            String phone = String.valueOf(10000000000L + n);
            targetPhoneCiphers.add(aes.encryptHex(phone));
        }
        System.out.println("Target phone numbers encrypted: " + targetPhoneCiphers.size()
                + " (ciphertext length check: " + targetPhoneCiphers.get(0).length() + " chars)");

        List<String> fillerPhoneCiphers = new ArrayList<>(FILLER_ACTIVITY_COUNT * FILLER_COUNT_PER_ACTIVITY);
        for (int i = 1; i <= FILLER_ACTIVITY_COUNT; i++) {
            long base = 20000000000L + ((long) (i - 1) * FILLER_COUNT_PER_ACTIVITY);
            for (int n = 1; n <= FILLER_COUNT_PER_ACTIVITY; n++) {
                String phone = String.valueOf(base + n);
                fillerPhoneCiphers.add(aes.encryptHex(phone));
            }
        }
        System.out.println("Filler phone numbers encrypted: " + fillerPhoneCiphers.size());

        // --- 4. Validate all ciphertexts are valid Hex ---
        boolean allHex = true;
        String hexPattern = "^[0-9A-Fa-f]+$";
        for (int idx = 0; idx < targetPhoneCiphers.size(); idx++) {
            if (!targetPhoneCiphers.get(idx).matches(hexPattern)) {
                System.err.println("Invalid hex at target[" + idx + "]: " + targetPhoneCiphers.get(idx));
                allHex = false;
            }
        }
        for (int idx = 0; idx < fillerPhoneCiphers.size(); idx++) {
            if (!fillerPhoneCiphers.get(idx).matches(hexPattern)) {
                System.err.println("Invalid hex at filler[" + idx + "]: " + fillerPhoneCiphers.get(idx));
                allHex = false;
            }
        }
        if (!allHex) {
            System.err.println("ERROR: Some ciphertext values are not valid Hex. Aborting.");
            System.exit(1);
        }
        System.out.println("All ciphertext values are valid Hex.");

        // --- 5. Check ciphertext length consistency ---
        int targetLen = targetPhoneCiphers.get(0).length();
        int firstFillerLen = fillerPhoneCiphers.get(0).length();
        System.out.println("Target ciphertext length: " + targetLen + " chars");
        System.out.println("Filler ciphertext length: " + firstFillerLen + " chars");
        if (targetLen != firstFillerLen) {
            System.err.println("WARNING: target and filler ciphertext lengths differ ("
                    + targetLen + " vs " + firstFillerLen + ")");
        }

        // --- 6. Generate SQL ---
        StringBuilder sql = new StringBuilder();
        sql.append("-- ============================================================\n");
        sql.append("-- LOCAL BENCHMARK ONLY — GENERATED TOOL OUTPUT\n");
        sql.append("-- ============================================================\n");
        sql.append("-- This file was generated by BenchmarkSqlGenerator.\n");
        sql.append("-- winner_phone_number values are AES-encrypted (encryptHex)\n");
        sql.append("-- using the same algorithm as EncryptTypeHandler.\n");
        sql.append("-- Total records: ").append(TOTAL_COUNT)
          .append(" (target=").append(TARGET_COUNT)
          .append(", filler=").append(FILLER_ACTIVITY_COUNT * FILLER_COUNT_PER_ACTIVITY)
          .append(")\n");
        sql.append("-- Ciphertext length: ").append(targetLen).append(" chars per phone number\n");
        sql.append("-- ============================================================\n\n");

        // Variable declarations
        sql.append("SET @bm_activity_name = '").append(BMK_ACTIVITY_NAME).append("';\n");
        sql.append("SET @bm_prize_name    = '").append(BMK_PRIZE_NAME).append("';\n");
        sql.append("SET @bm_filler_prefix = '").append(BMK_FILLER_PREFIX).append("';\n\n");

        // Cleanup old benchmark data
        sql.append("-- 0. Cleanup old benchmark data (idempotent)\n");
        sql.append("START TRANSACTION;\n\n");
        sql.append("DELETE FROM winning_record\n");
        sql.append("WHERE activity_name = @bm_activity_name\n");
        sql.append("   OR activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$');\n\n");
        sql.append("DELETE FROM activity\n");
        sql.append("WHERE activity_name = @bm_activity_name\n");
        sql.append("   OR activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$');\n\n");
        sql.append("DELETE FROM prize\n");
        sql.append("WHERE name = @bm_prize_name;\n\n");
        sql.append("COMMIT;\n\n");

        // Insert target activity
        sql.append("-- 1. Create target activity + prize\n");
        sql.append("START TRANSACTION;\n\n");
        sql.append("INSERT INTO activity (activity_name, description, status)\n");
        sql.append("VALUES (@bm_activity_name, 'local benchmark only', 'COMPLETED');\n\n");
        sql.append("SET @benchmark_activity_id = LAST_INSERT_ID();\n\n");
        sql.append("INSERT INTO prize (name, description, price, image_url)\n");
        sql.append("VALUES (@bm_prize_name, 'local benchmark only', 1.00, NULL);\n\n");
        sql.append("SET @benchmark_prize_id = LAST_INSERT_ID();\n\n");

        // Insert 9 filler activities
        sql.append("-- 2. Create 9 filler activities\n");
        sql.append("INSERT INTO activity (activity_name, description, status)\n");
        sql.append("WITH RECURSIVE filler_num (i) AS (\n");
        sql.append("    SELECT 1\n");
        sql.append("    UNION ALL\n");
        sql.append("    SELECT i + 1 FROM filler_num WHERE i < 9\n");
        sql.append(")\n");
        sql.append("SELECT CONCAT(@bm_filler_prefix, LPAD(i, 2, '0'), '__'), 'local benchmark only', 'COMPLETED'\n");
        sql.append("FROM filler_num;\n\n");

        // Insert 1000 target winning records with encrypted phone
        sql.append("-- 3. Insert ").append(TARGET_COUNT).append(" target winning_record (encrypted phone)\n");
        sql.append("INSERT INTO winning_record (activity_id, activity_name, prize_id, prize_name,\n");
        sql.append("    prize_tier, winner_id, winner_name, winner_email, winner_phone_number, winning_time)\n");
        sql.append("VALUES\n");

        for (int n = 1; n <= TARGET_COUNT; n++) {
            String cipher = targetPhoneCiphers.get(n - 1);
            long winnerId = 900000000000L + n;
            String winnerName = String.format("benchmark-user-%04d", n);
            String winnerEmail = String.format("benchmark-%04d@example.invalid", n);
            sql.append("  (@benchmark_activity_id, @bm_activity_name, @benchmark_prize_id, @bm_prize_name,\n");
            sql.append("   'FIRST_PRIZE', ").append(winnerId)
              .append(", '").append(winnerName).append("'")
              .append(", '").append(winnerEmail).append("'")
              .append(", '").append(cipher).append("'")
              .append(", '2026-08-11 00:00:00')");
            if (n < TARGET_COUNT) {
                sql.append(",\n");
            } else {
                sql.append("\n");
            }
        }
        sql.append(";\n\n");

        // Insert 9000 filler winning records with encrypted phone
        sql.append("-- 4. Insert ").append(FILLER_ACTIVITY_COUNT * FILLER_COUNT_PER_ACTIVITY)
          .append(" filler winning_record (encrypted phone)\n");
        sql.append("INSERT INTO winning_record (activity_id, activity_name, prize_id, prize_name,\n");
        sql.append("    prize_tier, winner_id, winner_name, winner_email, winner_phone_number, winning_time)\n");
        sql.append("VALUES\n");

        int rowCount = 0;
        for (int i = 1; i <= FILLER_ACTIVITY_COUNT; i++) {
            long baseWinnerId = 800000000000L + ((long) (i - 1) * FILLER_COUNT_PER_ACTIVITY);
            long phoneBase = 20000000000L + ((long) (i - 1) * FILLER_COUNT_PER_ACTIVITY);
            String fillerNamePrefix = String.format("filler-user-%02d-", i);
            String fillerEmailPrefix = String.format("filler-%02d-", i);
            for (int n = 1; n <= FILLER_COUNT_PER_ACTIVITY; n++) {
                long winnerId = baseWinnerId + n;
                long phonePlain = phoneBase + n;
                String cipher = fillerPhoneCiphers.get(rowCount);
                String winnerName = fillerNamePrefix + String.format("%04d", n);
                String winnerEmail = fillerEmailPrefix + String.format("%04d", n) + "@example.invalid";
                sql.append("  ((SELECT id FROM activity WHERE activity_name = CONCAT(@bm_filler_prefix, LPAD(")
                  .append(i).append(", 2, '0'), '__')), CONCAT(@bm_filler_prefix, LPAD(")
                  .append(i).append(", 2, '0'), '__'), @benchmark_prize_id, @bm_prize_name,\n");
                sql.append("    'FIRST_PRIZE', ").append(winnerId)
                  .append(", '").append(winnerName).append("'")
                  .append(", '").append(winnerEmail).append("'")
                  .append(", '").append(cipher).append("'")
                  .append(", '2026-08-11 00:00:00')");
                rowCount++;
                if (rowCount < FILLER_ACTIVITY_COUNT * FILLER_COUNT_PER_ACTIVITY) {
                    sql.append(",\n");
                } else {
                    sql.append("\n");
                }
            }
        }
        sql.append(";\n\n");
        sql.append("COMMIT;\n\n");

        // Summary
        sql.append("-- 5. Verification query\n");
        sql.append("SELECT\n");
        sql.append("    @benchmark_activity_id AS benchmark_activity_id,\n");
        sql.append("    @benchmark_prize_id AS benchmark_prize_id,\n");
        sql.append("    @bm_activity_name AS benchmark_activity_name,\n");
        sql.append("    @bm_prize_name AS benchmark_prize_name,\n");
        sql.append("    COUNT(*) AS seeded_record_count,\n");
        sql.append("    COUNT(DISTINCT winner_id) AS distinct_winner_count,\n");
        sql.append("    MIN(winner_id) AS min_winner_id,\n");
        sql.append("    MAX(winner_id) AS max_winner_id\n");
        sql.append("FROM winning_record\n");
        sql.append("WHERE activity_name = @bm_activity_name;\n");

        // --- 7. Write to file ---
        java.nio.file.Path dir = java.nio.file.Paths.get(outputDir);
        try {
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Path outFile = dir.resolve("seed-winning-records.generated.sql");
            java.nio.file.Files.writeString(outFile, sql.toString(),
                    java.nio.charset.StandardCharsets.UTF_8);
            System.out.println("\nGenerated SQL: " + outFile.toAbsolutePath());
            System.out.println("File size: " + java.nio.file.Files.size(outFile) + " bytes");
        } catch (Exception e) {
            System.err.println("ERROR writing output file: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }

        System.out.println("\n=== GENERATION COMPLETE ===");
        System.out.println("Total phone numbers encrypted: " + (targetPhoneCiphers.size() + fillerPhoneCiphers.size()));
        System.out.println("Ciphertext length per number: " + targetLen + " chars (validated as Hex)");
        System.out.println("No secret values were written to the SQL file.");
    }
}