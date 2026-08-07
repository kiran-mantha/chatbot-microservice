package com.chatbot.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.security.MessageDigest;

@Service
public class HashService {

    private static final Logger log = LoggerFactory.getLogger(HashService.class);

    public String sha256(MultipartFile file) {
        try (InputStream is = file.getInputStream()) {
            return sha256(is);
        } catch (Exception e) {
            log.error("Failed to calculate SHA-256 hash for MultipartFile: {}", e.getMessage());
            throw new RuntimeException("SHA-256 computation failed", e);
        }
    }

    public String sha256(InputStream inputStream) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                digest.update(buffer, 0, bytesRead);
            }
            return bytesToHex(digest.digest());
        } catch (Exception e) {
            log.error("Failed to calculate SHA-256 hash from InputStream: {}", e.getMessage());
            throw new RuntimeException("SHA-256 computation failed", e);
        }
    }

    public String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(bytes);
            return bytesToHex(hash);
        } catch (Exception e) {
            log.error("Failed to calculate SHA-256 hash from byte array: {}", e.getMessage());
            throw new RuntimeException("SHA-256 computation failed", e);
        }
    }

    private String bytesToHex(byte[] hash) {
        StringBuilder hexString = new StringBuilder(2 * hash.length);
        for (byte b : hash) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == 1) {
                hexString.append('0');
            }
            hexString.append(hex);
        }
        return hexString.toString();
    }
}
