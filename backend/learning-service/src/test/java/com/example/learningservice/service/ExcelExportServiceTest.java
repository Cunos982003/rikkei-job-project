package com.example.learningservice.service;

import com.example.learningservice.model.dto.response.staff.CandidateInfoDto;
import com.example.learningservice.model.dto.response.staff.EnrollmentProgressDto;
import com.example.learningservice.model.dto.response.staff.MissingSkillDto;
import com.example.learningservice.model.dto.response.staff.UpskillingCandidateDto;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ExcelExportServiceTest {

    private final ExcelExportService service = new ExcelExportService();

    @Test
    void exportsValidXlsxWithHeadersAndVietnameseContent() throws Exception {
        UpskillingCandidateDto candidate = sampleCandidate(1);

        byte[] bytes = service.exportUpskillingCandidates(List.of(candidate));

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet("Dao tao bo sung");
            assertThat(sheet).isNotNull();
            assertThat(sheet.getPhysicalNumberOfRows()).isEqualTo(2);

            Row header = sheet.getRow(0);
            assertThat(header.getCell(0).getStringCellValue()).isEqualTo("STT");
            assertThat(header.getCell(1).getStringCellValue()).isEqualTo("Họ và tên");
            assertThat(header.getCell(10).getStringCellValue()).isEqualTo("Trạng thái");

            Row row = sheet.getRow(1);
            assertThat(row.getCell(0).getNumericCellValue()).isEqualTo(1.0);
            assertThat(row.getCell(1).getStringCellValue()).isEqualTo("Nguyễn Văn An 1");
            assertThat(row.getCell(4).getStringCellValue()).isEqualTo("RA-JAVA-2026");
            assertThat(row.getCell(7).getStringCellValue()).contains("Java Core");
            assertThat(row.getCell(8).getStringCellValue()).contains("Spring Boot nâng cao");
            assertThat(row.getCell(9).getNumericCellValue()).isEqualTo(75.5);
            assertThat(row.getCell(10).getStringCellValue()).isEqualTo("Đang học");
        }
    }

    @Test
    void streams10000CandidatesUsingSxssfWithoutOom() throws Exception {
        int count = 10_000;
        List<UpskillingCandidateDto> candidates = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            candidates.add(sampleCandidate(i));
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportUpskillingCandidates(candidates, out);
        byte[] bytes = out.toByteArray();

        assertThat(bytes).isNotEmpty();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet("Dao tao bo sung");
            assertThat(sheet).isNotNull();
            assertThat(sheet.getLastRowNum()).isEqualTo(count);
            assertThat(sheet.getRow(1).getCell(1).getStringCellValue()).isEqualTo("Nguyễn Văn An 1");
            assertThat(sheet.getRow(count).getCell(0).getNumericCellValue()).isEqualTo(10_000.0);
            assertThat(sheet.getRow(count).getCell(1).getStringCellValue()).isEqualTo("Nguyễn Văn An 10000");
        }
    }

    @Test
    void handlesNullAndEmptyCandidateListsGracefully() throws Exception {
        byte[] bytes = service.exportUpskillingCandidates(null);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet("Dao tao bo sung");
            assertThat(sheet).isNotNull();
            assertThat(sheet.getPhysicalNumberOfRows()).isEqualTo(1);
        }
    }

    private UpskillingCandidateDto sampleCandidate(int index) {
        return UpskillingCandidateDto.builder()
                .candidate(CandidateInfoDto.builder()
                        .userId(UUID.randomUUID())
                        .fullName("Nguyễn Văn An " + index)
                        .email("candidate" + index + "@rikkeijobs.test")
                        .phone("0912345678")
                        .build())
                .classCode("RA-JAVA-2026")
                .courseName("Khóa đào tạo Kỹ sư Phần mềm Java")
                .target("Java Backend Fresher")
                .missingSkills(List.of(MissingSkillDto.builder()
                        .skillId("JAVA_CORE")
                        .skillName("Java Core")
                        .required(80)
                        .current(60)
                        .gap(20)
                        .build()))
                .enrollments(List.of(EnrollmentProgressDto.builder()
                        .course("Spring Boot nâng cao")
                        .progress(new BigDecimal("50"))
                        .score(new BigDecimal("8.5"))
                        .status("IN_PROGRESS")
                        .build()))
                .readiness(75.5)
                .status("IN_PROGRESS")
                .build();
    }
}
