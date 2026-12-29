package com.example.ai_career_service.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.ai_career_service.utils.AiPiiMasker;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class AiPiiMaskerTest {

    static Stream<Arguments> piiSamples() {
        return Stream.of(
                // 0. Exact acceptance criterion sample
                Arguments.of(
                        "a@b.com, 0912345678",
                        "[EMAIL], [PHONE]"),
                // 1. Standard email
                Arguments.of(
                        "Liên hệ qua email nguyenvana@gmail.com để nhận JD",
                        "Liên hệ qua email [EMAIL] để nhận JD"),
                // 2. Multiple emails with dots and plus
                Arguments.of(
                        "Email chính: dev.team+hiring@rikkei.vn, phụ: hr_01@company.com.vn",
                        "Email chính: [EMAIL], phụ: [EMAIL]"),
                // 3. VN phone starting with 0
                Arguments.of(
                        "Số điện thoại của tôi là 0987654321",
                        "Số điện thoại của tôi là [PHONE]"),
                // 4. VN phone starting with +84
                Arguments.of(
                        "Gọi +84912345678 trong giờ hành chính",
                        "Gọi [PHONE] trong giờ hành chính"),
                // 5. VN phone starting with 84 (without +)
                Arguments.of(
                        "Zalo: 84381234567",
                        "Zalo: [PHONE]"),
                // 6. VN phone with spaces and dots
                Arguments.of(
                        "SĐT: 0912 345 678 hoặc 0905.111.222",
                        "SĐT: [PHONE] hoặc [PHONE]"),
                // 7. VN phone with +84 and hyphens
                Arguments.of(
                        "Hotline cá nhân: +84 987-654-321",
                        "Hotline cá nhân: [PHONE]"),
                // 8. 12-digit CCCD
                Arguments.of(
                        "Số CCCD: 001201012345 cấp tại Hà Nội",
                        "Số CCCD: [ID] cấp tại Hà Nội"),
                // 9. 12-digit CCCD starting with 079 (should become [ID], not [PHONE])
                Arguments.of(
                        "CCCD 079099012345 và SĐT 0791234567",
                        "CCCD [ID] và SĐT [PHONE]"),
                // 10. Combined email + phone + CCCD in one prompt
                Arguments.of(
                        "Tôi là Minh, email minh.le@example.org, SĐT 0356789123, CCCD 036098001122.",
                        "Tôi là Minh, email [EMAIL], SĐT [PHONE], CCCD [ID]."),
                // 11. UUID must NOT be masked as CCCD
                Arguments.of(
                        "jobId=550e8400-e29b-41d4-a716-446655440000&userId=12345678-1234-1234-1234-446655440000",
                        "jobId=550e8400-e29b-41d4-a716-446655440000&userId=12345678-1234-1234-1234-446655440000"),
                // 12. Normal years, scores, and salary numbers must remain untouched
                Arguments.of(
                        "Kinh nghiệm 5 năm từ 2020-2025, mức lương mong muốn 25000000 VND.",
                        "Kinh nghiệm 5 năm từ 2020-2025, mức lương mong muốn 25000000 VND."),
                // 13. Group 1: JWT & API Keys & Account credentials
                Arguments.of(
                        "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3OCJ9.abcDEF123456, api_key=sk-proj-abc1234567890XYZ9876, password=MySecret123, username=an.nv",
                        "Authorization: Bearer [JWT], api_key=[API_KEY], password=[PASSWORD], username=[USERNAME]"),
                // 14. Group 1: Passport, Tax ID, DOB, Gender, Street address keeping City
                Arguments.of(
                        "Hộ chiếu: B1234567, MST: 0123456789, ngày sinh: 15/08/2000, giới tính: Nam, Số nhà 12, Đường Duy Tân, Hà Nội",
                        "Hộ chiếu: [PASSPORT], MST: [TAX_ID], ngày sinh: [DOB], giới tính: [GENDER], [ADDRESS_DETAIL], [ADDRESS_DETAIL], Hà Nội"),
                // 15. Group 2: Financial numbers masked ONLY with context keywords
                Arguments.of(
                        "STK: 19034567890123, Số thẻ: 4111 2222 3333 4444, lương mong muốn 25000000",
                        "STK: [BANK_ACCOUNT], Số thẻ: [CARD_NUMBER], lương mong muốn 25000000"),
                // 16. Student / learner IDs
                Arguments.of(
                        "Học viên std-001 (HV202601, SV9988, lmsUserId: lms-u-42, Mã sinh viên: B21DCCN001)",
                        "Học viên [STUDENT_ID] ([STUDENT_ID], [STUDENT_ID], lmsUserId: [STUDENT_ID], Mã sinh viên: [STUDENT_ID])")
        );
    }

    @ParameterizedTest
    @MethodSource("piiSamples")
    void masksPiiAccordingToPolicy(String input, String expected) {
        assertThat(AiPiiMasker.mask(input)).isEqualTo(expected);
    }

    @Test
    void handlesNullAndEmptyGracefully() {
        assertThat(AiPiiMasker.mask(null)).isNull();
        assertThat(AiPiiMasker.mask("")).isEmpty();
    }

    @Test
    void supportsTwoWayCandidateNamePseudonymization() {
        String prompt = "Chào bạn, hồ sơ của Nguyễn Văn An (cvTitle: CV Java - nguyễn văn an) rất tốt.";
        String masked = AiPiiMasker.pseudonymizeName(prompt, "Nguyễn Văn An", AiPiiMasker.CANDIDATE_NAME_PLACEHOLDER);

        assertThat(masked).doesNotContain("Nguyễn Văn An").doesNotContain("nguyễn văn an");
        assertThat(masked).contains(AiPiiMasker.CANDIDATE_NAME_PLACEHOLDER);

        String aiReply = "Chào " + AiPiiMasker.CANDIDATE_NAME_PLACEHOLDER + ", bạn đáp ứng tốt vị trí Backend.";
        String restored = AiPiiMasker.depseudonymizeName(aiReply, "Nguyễn Văn An", AiPiiMasker.CANDIDATE_NAME_PLACEHOLDER);

        assertThat(restored).isEqualTo("Chào Nguyễn Văn An, bạn đáp ứng tốt vị trí Backend.");
    }

    @Test
    void supportsUnaccentedCandidateNameAndNfdSensitiveJsonKeys() throws Exception {
        String prompt = "Ứng viên Nguyen Van An có mục tiêu Backend.";
        assertThat(AiPiiMasker.pseudonymizeName(prompt, "Nguyễn Văn An", AiPiiMasker.CANDIDATE_NAME_PLACEHOLDER))
                .contains(AiPiiMasker.CANDIDATE_NAME_PLACEHOLDER)
                .doesNotContain("Nguyen Van An");

        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var node = mapper.readTree("""
                {"họ_tên":"Nguyễn Văn An","địa_chỉ":"Số 10 Cầu Giấy","headline":"Java Dev"}
                """);
        var masked = AiPiiMasker.maskJson(node, mapper);
        assertThat(masked.get("họ_tên").asText()).isEqualTo(AiPiiMasker.CANDIDATE_NAME_PLACEHOLDER);
        assertThat(masked.get("địa_chỉ").asText()).isEqualTo("[ADDRESS_DETAIL]");
        assertThat(masked.get("headline").asText()).isEqualTo("Java Dev");
    }
}
