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
                        "Kinh nghiệm 5 năm từ 2020-2025, mức lương mong muốn 25000000 VND.")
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
}
