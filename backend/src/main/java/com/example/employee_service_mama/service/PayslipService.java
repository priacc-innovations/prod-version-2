package com.example.employee_service_mama.service;

import com.example.employee_service_mama.model.Payslip;
import com.example.employee_service_mama.model.PayslipDto;
import com.example.employee_service_mama.model.Users;
import com.example.employee_service_mama.repository.PayslipRepository;
import com.example.employee_service_mama.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.time.Duration;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PayslipService {

    private final PayslipRepository repo;
    private final UserRepository userRepo;
    private final S3Client s3;

    private final String BUCKET = "teamhub-real-bucket";

    // --------------------- UPLOAD TO S3 ---------------------
    public Payslip upload(String empid, Integer month, Integer year, MultipartFile file) throws Exception {

        Users user = userRepo.findByEmpid(empid)
                .orElseThrow(() -> new RuntimeException("User not found: " + empid));

        String fullName = user.getFullName().trim().replaceAll("\\s+", "_");

        int safeMonth = (month >= 1 && month <= 12) ? month : LocalDate.now().getMonthValue();
        String monthName = Month.of(safeMonth).name();

        // Correct folder (NO bucket name inside key)
        String folder = monthName + "_" + year;

        // Correct S3 key
        String s3Key = folder + "/" + empid + "-" + fullName + ".pdf";

        // Upload to S3
        PutObjectRequest req = PutObjectRequest.builder()
                .bucket(BUCKET)
                .key(s3Key)
                .contentType("application/pdf")
                .build();

        s3.putObject(req, software.amazon.awssdk.core.sync.RequestBody.fromBytes(file.getBytes()));

        Payslip payslip = Payslip.builder()
                .empid(empid)
                .fullName(user.getFullName())
                .month(safeMonth)
                .year(year)
                .fileName(s3Key)
                .cloudinaryPublicId(s3Key)   // storing S3 key here
                .uploadedOn(LocalDate.now())
                .build();

        return repo.save(payslip);
    }

    // --------------------- GENERATE SIGNED URL ---------------------
    public String generateSignedUrl(Integer id) {

        Payslip p = repo.findById(id)
                .orElseThrow(() -> new RuntimeException("Payslip not found"));

        String key = p.getCloudinaryPublicId(); // Example: NOVEMBER_2025/PIPL0086-Devika.pdf

        // Presigner MUST match S3Client region + credentials
        S3Presigner presigner = S3Presigner.builder()
                .region(s3.serviceClientConfiguration().region())
                .credentialsProvider(s3.serviceClientConfiguration().credentialsProvider())
                .build();

        GetObjectRequest get = GetObjectRequest.builder()
                .bucket(BUCKET)
                .key(key)
                .build();

        GetObjectPresignRequest presign = GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(30))
                .getObjectRequest(get)
                .build();

        return presigner.presignGetObject(presign).url().toString();
    }

    // --------------------- LIST DTO ---------------------
    public List<PayslipDto> getPayslipDtos(String empid) {
        return repo.findByEmpidOrderByYearDescMonthDesc(empid)
                .stream()
                .map(p -> new PayslipDto(
                        p.getId(),
                        p.getMonth(),
                        p.getYear(),
                        p.getFileName(),
                        p.getUploadedOn(),
                        p.getEmpid(),
                        p.getFullName()
                ))
                .toList();
    }
}
