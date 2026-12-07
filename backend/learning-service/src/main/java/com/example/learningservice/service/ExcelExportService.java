package com.example.learningservice.service;

import com.example.learningservice.model.dto.response.staff.EnrollmentProgressDto;
import com.example.learningservice.model.dto.response.staff.MissingSkillDto;
import com.example.learningservice.model.dto.response.staff.UpskillingCandidateDto;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Dịch vụ xuất báo cáo danh sách đào tạo bổ sung ra định dạng Excel (.xlsx)
 * sử dụng Apache POI {@link SXSSFWorkbook} (streaming, window 100 dòng) để tránh OOM khi dữ liệu lớn.
 */
@Service
public class ExcelExportService {

    static final int STREAMING_WINDOW_SIZE = 100;

    private static final String[] HEADERS = {
            "STT",
            "Họ và tên",
            "Email",
            "Số điện thoại",
            "Mã lớp",
            "Khoá đào tạo",
            "Mục tiêu nghề nghiệp",
            "Kỹ năng còn thiếu",
            "Khoá học bổ sung & Tiến độ",
            "Độ sẵn sàng (%)",
            "Trạng thái"
    };

    private static final int[] COL_WIDTHS = {
            6, 24, 28, 15, 16, 36, 26, 36, 44, 16, 18
    };

    public byte[] exportUpskillingCandidates(List<UpskillingCandidateDto> candidates) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            exportUpskillingCandidates(candidates, baos);
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Không thể khởi tạo tệp Excel báo cáo đào tạo bổ sung", e);
        }
    }

    public void exportUpskillingCandidates(List<UpskillingCandidateDto> candidates, OutputStream outputStream) {
        SXSSFWorkbook workbook = new SXSSFWorkbook(STREAMING_WINDOW_SIZE);
        workbook.setCompressTempFiles(true);
        try {
            Sheet sheet = workbook.createSheet("Dao tao bo sung");
            for (int c = 0; c < COL_WIDTHS.length; c++) {
                sheet.setColumnWidth(c, COL_WIDTHS[c] * 256);
            }

            CellStyle headerStyle = createHeaderStyle(workbook);
            CellStyle dataStyle = createDataStyle(workbook);

            Row headerRow = sheet.createRow(0);
            headerRow.setHeightInPoints(28f);
            for (int c = 0; c < HEADERS.length; c++) {
                Cell cell = headerRow.createCell(c);
                cell.setCellValue(HEADERS[c]);
                cell.setCellStyle(headerStyle);
            }

            if (candidates != null) {
                for (int i = 0; i < candidates.size(); i++) {
                    UpskillingCandidateDto dto = candidates.get(i);
                    Row row = sheet.createRow(i + 1);

                    setNumericCell(row, 0, i + 1, dataStyle);
                    setStringCell(row, 1, dto.getCandidate() != null ? safe(dto.getCandidate().getFullName()) : "", dataStyle);
                    setStringCell(row, 2, dto.getCandidate() != null ? safe(dto.getCandidate().getEmail()) : "", dataStyle);
                    setStringCell(row, 3, dto.getCandidate() != null ? safe(dto.getCandidate().getPhone()) : "", dataStyle);
                    setStringCell(row, 4, safe(dto.getClassCode()), dataStyle);
                    setStringCell(row, 5, safe(dto.getCourseName()), dataStyle);
                    setStringCell(row, 6, safe(dto.getTarget()), dataStyle);
                    setStringCell(row, 7, formatMissingSkills(dto.getMissingSkills()), dataStyle);
                    setStringCell(row, 8, formatEnrollments(dto.getEnrollments()), dataStyle);
                    setNumericCell(row, 9, dto.getReadiness() != null ? dto.getReadiness() : 0.0, dataStyle);
                    setStringCell(row, 10, translateStatus(dto.getStatus()), dataStyle);
                }
            }

            workbook.write(outputStream);
            outputStream.flush();
        } catch (IOException e) {
            throw new IllegalStateException("Không thể xuất tệp Excel báo cáo đào tạo bổ sung", e);
        } finally {
            workbook.dispose();
            try {
                workbook.close();
            } catch (IOException ignored) {
            }
        }
    }

    private CellStyle createHeaderStyle(SXSSFWorkbook workbook) {
        Font headerFont = workbook.createFont();
        headerFont.setBold(true);
        headerFont.setFontHeightInPoints((short) 11);
        headerFont.setFontName("Calibri");
        headerFont.setColor(IndexedColors.WHITE.getIndex());

        CellStyle style = workbook.createCellStyle();
        style.setFont(headerFont);
        if (style instanceof XSSFCellStyle xssfStyle) {
            xssfStyle.setFillForegroundColor(new XSSFColor(new byte[]{0x1E, 0x3A, (byte) 0x8A}, null));
        } else {
            style.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        }
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        applyThinBorders(style);
        return style;
    }

    private CellStyle createDataStyle(SXSSFWorkbook workbook) {
        Font dataFont = workbook.createFont();
        dataFont.setFontHeightInPoints((short) 11);
        dataFont.setFontName("Calibri");

        CellStyle style = workbook.createCellStyle();
        style.setFont(dataFont);
        style.setVerticalAlignment(VerticalAlignment.TOP);
        style.setWrapText(true);
        applyThinBorders(style);
        return style;
    }

    private void applyThinBorders(CellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setTopBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setBottomBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setLeftBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setRightBorderColor(IndexedColors.GREY_25_PERCENT.getIndex());
    }

    private void setStringCell(Row row, int colIdx, String value, CellStyle style) {
        Cell cell = row.createCell(colIdx);
        String sanitized = value != null ? value : "";
        if (!sanitized.isEmpty()) {
            char first = sanitized.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                sanitized = "'" + sanitized;
            }
        }
        cell.setCellValue(sanitized);
        cell.setCellStyle(style);
    }

    private void setNumericCell(Row row, int colIdx, double value, CellStyle style) {
        Cell cell = row.createCell(colIdx);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private String safe(String value) {
        return value != null ? value : "";
    }

    private String formatMissingSkills(List<MissingSkillDto> skills) {
        if (skills == null || skills.isEmpty()) {
            return "Không có";
        }
        return skills.stream()
                .map(s -> s.getSkillName() + " (thiếu " + s.getGap() + "đ)")
                .collect(Collectors.joining("; "));
    }

    private String formatEnrollments(List<EnrollmentProgressDto> enrollments) {
        if (enrollments == null || enrollments.isEmpty()) {
            return "Chưa ghi danh";
        }
        return enrollments.stream()
                .map(e -> {
                    String prog = e.getProgress() != null ? e.getProgress().stripTrailingZeros().toPlainString() + "%" : "0%";
                    String score = e.getScore() != null ? ", điểm " + e.getScore().stripTrailingZeros().toPlainString() : "";
                    return e.getCourse() + " (" + prog + score + " - " + translateStatus(e.getStatus()) + ")";
                })
                .collect(Collectors.joining("\n"));
    }

    private String translateStatus(String status) {
        if (status == null) {
            return "";
        }
        return switch (status.toUpperCase()) {
            case "IN_PROGRESS" -> "Đang học";
            case "COMPLETED" -> "Đã hoàn thành";
            case "ENROLLED" -> "Đã ghi danh";
            case "FAILED" -> "Chưa đạt";
            case "NOT_STARTED" -> "Chưa bắt đầu";
            default -> status;
        };
    }
}
