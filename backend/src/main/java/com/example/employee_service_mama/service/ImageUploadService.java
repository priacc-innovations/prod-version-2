package com.example.employee_service_mama.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;

import java.time.Duration;

@Service
@RequiredArgsConstructor
public class ImageUploadService {

    private final S3Client s3Client;

    private final String BUCKET = "teamhub-real-bucket";

    // -------------------- UPLOAD IMAGE --------------------
    public String uploadProfileImage(MultipartFile file) {

        try {
            String fileName = "profile_images/" + System.currentTimeMillis() + "_" + file.getOriginalFilename();

            PutObjectRequest putRequest = PutObjectRequest.builder()
                    .bucket(BUCKET)
                    .key(fileName)
                    .contentType(file.getContentType())
                    .build();

            s3Client.putObject(putRequest,
                    software.amazon.awssdk.core.sync.RequestBody.fromBytes(file.getBytes())
            );

            // Generate signed URL (valid for 1 hour)
            S3Presigner presigner = S3Presigner.create();

            GetObjectRequest getReq = GetObjectRequest.builder()
                    .bucket(BUCKET)
                    .key(fileName)
                    .build();

            GetObjectPresignRequest presignReq = GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofHours(1))
                    .getObjectRequest(getReq)
                    .build();

            String signedUrl = presigner.presignGetObject(presignReq).url().toString();

            return signedUrl;

        } catch (Exception e) {
            throw new RuntimeException("Image upload failed: " + e.getMessage());
        }
    }


    // -------------------- DELETE IMAGE FROM S3 --------------------
    public void deleteImage(String key) {

        try {
            DeleteObjectRequest deleteReq = DeleteObjectRequest.builder()
                    .bucket(BUCKET)
                    .key(key) // store only 'profile_images/filename.jpg'
                    .build();

            s3Client.deleteObject(deleteReq);

        } catch (Exception e) {
            throw new RuntimeException("Failed to delete image: " + e.getMessage());
        }
    }
}
