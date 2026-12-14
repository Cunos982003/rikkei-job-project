package com.example.recruitment_service.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/reports/recruitment")
public class ReportController {

    // 1. API Lấy dữ liệu JSON (Trả về cho biểu đồ và thẻ số)
    @GetMapping
    public Map<String, Object> getRecruitmentReport(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String companyId,
            @RequestParam(required = false) String jobId,
            @RequestParam(required = false) String courseName) {

        Map<String, Object> response = new HashMap<>();

        // Totals
        Map<String, Integer> totals = new HashMap<>();
        totals.put("views", 1250);
        totals.put("applications", 320);
        totals.put("interviews", 85);
        totals.put("offers", 25);
        totals.put("hires", 15);
        response.put("totals", totals);

        // Funnel
        List<Map<String, Object>> funnel = new ArrayList<>();
        funnel.add(Map.of("step", "Xem JD", "count", 1250, "rate", 100));
        funnel.add(Map.of("step", "Ứng tuyển", "count", 320, "rate", 25.6));
        funnel.add(Map.of("step", "Phỏng vấn", "count", 85, "rate", 26.5));
        funnel.add(Map.of("step", "Offer", "count", 25, "rate", 29.4));
        funnel.add(Map.of("step", "Nhận việc", "count", 15, "rate", 60));
        response.put("funnel", funnel);

        // By Day
        List<Map<String, Object>> byDay = new ArrayList<>();
        byDay.add(Map.of("date", "01/11", "applications", 20, "interviews", 8, "offers", 3, "hires", 2));
        byDay.add(Map.of("date", "05/11", "applications", 35, "interviews", 12, "offers", 6, "hires", 5));
        byDay.add(Map.of("date", "10/11", "applications", 40, "interviews", 15, "offers", 5, "hires", 3));
        response.put("byDay", byDay);

        // By Job
        List<Map<String, Object>> byJob = new ArrayList<>();
        byJob.add(Map.of("jobId", "1", "jobTitle", "Thực tập sinh Java Backend", "views", 500, "applications", 150, "interviews", 40, "offers", 10, "hires", 8));
        byJob.add(Map.of("jobId", "2", "jobTitle", "Frontend ReactJS", "views", 450, "applications", 120, "interviews", 30, "offers", 12, "hires", 5));
        byJob.add(Map.of("jobId", "3", "jobTitle", "DevOps Engineer", "views", 300, "applications", 50, "interviews", 15, "offers", 3, "hires", 2));
        response.put("byJob", byJob);

        response.put("byCompany", new ArrayList<>());

        return response;
    }

    // 2. API Xuất File Excel
    @GetMapping("/export")
    public void exportRecruitmentReport(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String companyId,
            @RequestParam(required = false) String jobId,
            @RequestParam(required = false) String courseName,
            HttpServletResponse response) throws IOException {

        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename=\"bao_cao_tuyen_dung.xlsx\"");

        try (Workbook workbook = new XSSFWorkbook()) {
            // Tạo Style cho Header
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);

            // --- SHEET 1: TỔNG QUAN ---
            Sheet sheetOverview = workbook.createSheet("Tổng quan");
            Row row1 = sheetOverview.createRow(0);
            Cell cell00 = row1.createCell(0); cell00.setCellValue("Chỉ số"); cell00.setCellStyle(headerStyle);
            Cell cell01 = row1.createCell(1); cell01.setCellValue("Số lượng"); cell01.setCellStyle(headerStyle);

            Row row2 = sheetOverview.createRow(1);
            row2.createCell(0).setCellValue("Lượt xem JD");
            row2.createCell(1).setCellValue(1250);

            Row row3 = sheetOverview.createRow(2);
            row3.createCell(0).setCellValue("Ứng tuyển");
            row3.createCell(1).setCellValue(320);

            // --- SHEET 2: THEO JD ---
            Sheet sheetJob = workbook.createSheet("Theo JD");
            Row headerJob = sheetJob.createRow(0);
            String[] jobCols = {"Tên JD", "Lượt xem", "Ứng tuyển", "Phỏng vấn", "Offer", "Nhận việc"};
            for (int i = 0; i < jobCols.length; i++) {
                Cell cell = headerJob.createCell(i);
                cell.setCellValue(jobCols[i]);
                cell.setCellStyle(headerStyle);
            }
            // Ghi dữ liệu mẫu vào Sheet 2
            Row dataJob = sheetJob.createRow(1);
            dataJob.createCell(0).setCellValue("Thực tập sinh Java Backend");
            dataJob.createCell(1).setCellValue(500);
            dataJob.createCell(2).setCellValue(150);
            dataJob.createCell(3).setCellValue(40);
            dataJob.createCell(4).setCellValue(10);
            dataJob.createCell(5).setCellValue(8);

            // --- SHEET 3: THEO DOANH NGHIỆP ---
            Sheet sheetCompany = workbook.createSheet("Theo doanh nghiệp");
            Row headerComp = sheetCompany.createRow(0);
            String[] compCols = {"Tên Doanh nghiệp", "Lượt xem", "Ứng tuyển"};
            for (int i = 0; i < compCols.length; i++) {
                Cell cell = headerComp.createCell(i);
                cell.setCellValue(compCols[i]);
                cell.setCellStyle(headerStyle);
            }
            Row dataComp = sheetCompany.createRow(1);
            dataComp.createCell(0).setCellValue("Công ty TNHH Rikkei");
            dataComp.createCell(1).setCellValue(1250);
            dataComp.createCell(2).setCellValue(320);

            // Auto-size cột cho đẹp
            for (int i = 0; i < 6; i++) {
                sheetOverview.autoSizeColumn(i);
                sheetJob.autoSizeColumn(i);
                sheetCompany.autoSizeColumn(i);
            }

            workbook.write(response.getOutputStream());
        }
    }
}