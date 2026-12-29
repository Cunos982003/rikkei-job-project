package com.example.ai_career_service.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.text.Normalizer;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Masks personal identifiable information (PII) before sending prompts to external AI models
 * and before persisting prompt_masked into ai_logs, plus 2-way candidate name pseudonymization.
 */
public final class AiPiiMasker {

    public static final String CANDIDATE_NAME_PLACEHOLDER = "[CANDIDATE_NAME]";

    // Group 1 - Authentication & Credentials (run before numeric patterns to avoid partial matches)
    private static final Pattern BEARER_JWT_PATTERN = Pattern.compile(
            "(?i)\\b(Bearer\\s+)eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b");
    private static final Pattern RAW_JWT_PATTERN = Pattern.compile(
            "\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b");
    private static final Pattern KNOWN_API_KEY_PATTERN = Pattern.compile(
            "\\b(?:sk-(?:proj-)?[A-Za-z0-9_-]{16,}|AIza[A-Za-z0-9_-]{20,}|ghp_[A-Za-z0-9]{20,}|xox[baprs]-[A-Za-z0-9-]{10,})\\b|(?<![A-Za-z0-9])AQ\\.[A-Za-z0-9._-]{20,}");
    private static final Pattern CONTEXT_SECRET_PATTERN = Pattern.compile(
            "(?i)(\\b(?:api[_-]?key|access[_-]?token|refresh[_-]?token|secret[_-]?key)\\b\\s*[:=]\\s*[\"']?)(?!\\[)([^\\s\"',;}]{6,})([\"']?)");
    private static final Pattern PASSWORD_PATTERN = Pattern.compile(
            "(?iu)(\\b(?:password|passwd|pwd)\\b|mật\\s*khẩu|mat\\s*khau)(\\s*[:=]\\s*[\"']?)(?!\\[)([^\\s\"',;}]{3,})([\"']?)");
    private static final Pattern USERNAME_PATTERN = Pattern.compile(
            "(?iu)(\\busername\\b|tên\\s*đăng\\s*nhập|ten\\s*dang\\s*nhap)(\\s*[:=]\\s*[\"']?)(?!\\[)([^\\s\"',;}]{3,})([\"']?)");

    // Group 1 - Contact & Personal IDs
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b");

    // 12-digit Vietnamese citizen ID (CCCD), bounded so UUID segments or longer numbers are not matched.
    private static final Pattern CCCD_PATTERN = Pattern.compile(
            "(?<![\\dA-Za-z-])\\d{12}(?![\\dA-Za-z-])");

    private static final Pattern PASSPORT_PATTERN = Pattern.compile(
            "(?iu)(hộ\\s*chiếu|ho\\s*chieu|passport)(\\s*[:=#]?\\s*)([A-Z]{1,2}\\d{6,8}|[A-Z]\\d{7})\\b");
    private static final Pattern TAX_ID_PATTERN = Pattern.compile(
            "(?iu)(mã\\s*số\\s*thuế|ma\\s*so\\s*thue|\\bmst\\b)(\\s*[:=#]?\\s*)(\\d{10}(?:-\\d{3})?)\\b");

    // Student / Learner IDs (e.g. std-001, HV12345, SV2024001, lmsUserId: ...)
    private static final Pattern STUDENT_ID_PREFIX_PATTERN = Pattern.compile(
            "(?i)\\b(?:std-\\d{2,}|(?:HV|SV)\\d{3,})\\b");
    private static final Pattern STUDENT_ID_CONTEXT_PATTERN = Pattern.compile(
            "(?iu)(\\b(?:lms[_-]?user[_-]?id|student[_-]?id|mssv)\\b|mã\\s*(?:học\\s*viên|sinh\\s*viên)|ma\\s*(?:hoc\\s*vien|sinh\\s*vien))(\\s*[:=#]?\\s*[\"']?)(?!\\[)([A-Za-z0-9_-]{3,32})([\"']?)");

    // Vietnamese mobile numbers: 0xx..., +84xx..., 84xx... with optional separators (space, dot, hyphen).
    private static final Pattern VN_PHONE_PATTERN = Pattern.compile(
            "(?<![\\dA-Za-z-])(?:\\+?84|0)[.\\s-]?(?:3[2-9]|5[25689]|7[06-9]|8[1-9]|9[0-9])(?:[.\\s-]?\\d){7}(?![\\dA-Za-z-])");

    // Group 1 - Personal info (DOB, gender, detailed street/ward address keeping city/province)
    private static final Pattern DOB_PATTERN = Pattern.compile(
            "(?iu)(ngày\\s*sinh|ngay\\s*sinh|sinh\\s*ngày|\\bdob\\b|date\\s*of\\s*birth)(\\s*[:=]?\\s*)(\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4})\\b");
    private static final Pattern GENDER_PATTERN = Pattern.compile(
            "(?iu)(giới\\s*tính|gioi\\s*tinh|\\bgender\\b)(\\s*[:=]?\\s*)(nam|nữ|nu|male|female|khác|khac)\\b");
    private static final Pattern STREET_ADDRESS_PATTERN = Pattern.compile(
            "(?u)(?<![\\p{L}\\d])(?:(?i:số\\s*nhà|so\\s*nha|ngõ|ngo|hẻm|hem|phường|phuong|quận|huyện|huyen)|(?i:xã|xa)(?!\\s+(?i:hội|hoi))|(?i:đường|duong)(?=\\s+(?:\\d|\\p{Lu}))|(?i:quan)(?=\\s+(?:\\d|\\p{Lu})))\\s+[^,\\n;]+");

    // Group 2 - Financial info (masked ONLY when accompanied by context keywords)
    private static final Pattern CARD_WITH_CONTEXT_PATTERN = Pattern.compile(
            "(?iu)(số\\s*thẻ|so\\s*the|thẻ\\s*ngân\\s*hàng|the\\s*ngan\\s*hang|\\bcard\\s*(?:no|number)?\\b|\\bvisa\\b|\\bmastercard\\b)(\\s*[:=#]?\\s*)((?:\\d{4}[\\s-]?){3}\\d{4})\\b");
    private static final Pattern BANK_ACCOUNT_WITH_CONTEXT_PATTERN = Pattern.compile(
            "(?iu)(số\\s*tài\\s*khoản|so\\s*tai\\s*khoan|tài\\s*khoản\\s*ngân\\s*hàng|\\bstk\\b|bank\\s*account|account\\s*(?:no|number))(\\s*[:=#]?\\s*)(\\d{6,20})\\b");

    private AiPiiMasker() {
    }

    public static String mask(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String result = BEARER_JWT_PATTERN.matcher(input).replaceAll("$1[JWT]");
        result = RAW_JWT_PATTERN.matcher(result).replaceAll("[JWT]");
        result = KNOWN_API_KEY_PATTERN.matcher(result).replaceAll("[API_KEY]");
        result = CONTEXT_SECRET_PATTERN.matcher(result).replaceAll("$1[SECRET]$3");
        result = PASSWORD_PATTERN.matcher(result).replaceAll("$1$2[PASSWORD]$4");
        result = USERNAME_PATTERN.matcher(result).replaceAll("$1$2[USERNAME]$4");

        result = CARD_WITH_CONTEXT_PATTERN.matcher(result).replaceAll("$1$2[CARD_NUMBER]");
        result = BANK_ACCOUNT_WITH_CONTEXT_PATTERN.matcher(result).replaceAll("$1$2[BANK_ACCOUNT]");

        result = EMAIL_PATTERN.matcher(result).replaceAll("[EMAIL]");
        result = PASSPORT_PATTERN.matcher(result).replaceAll("$1$2[PASSPORT]");
        result = TAX_ID_PATTERN.matcher(result).replaceAll("$1$2[TAX_ID]");
        result = STUDENT_ID_CONTEXT_PATTERN.matcher(result).replaceAll("$1$2[STUDENT_ID]$4");
        result = STUDENT_ID_PREFIX_PATTERN.matcher(result).replaceAll("[STUDENT_ID]");
        result = CCCD_PATTERN.matcher(result).replaceAll("[ID]");
        result = VN_PHONE_PATTERN.matcher(result).replaceAll("[PHONE]");

        result = DOB_PATTERN.matcher(result).replaceAll("$1$2[DOB]");
        result = GENDER_PATTERN.matcher(result).replaceAll("$1$2[GENDER]");
        result = STREET_ADDRESS_PATTERN.matcher(result).replaceAll("[ADDRESS_DETAIL]");
        return result;
    }

    /**
     * Recursively masks PII in all string leaf values of a JsonNode without mutating the original node.
     */
    public static JsonNode maskJson(JsonNode node, ObjectMapper objectMapper) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isTextual()) {
            return TextNode.valueOf(mask(node.asText()));
        }
        if (node.isArray()) {
            ArrayNode copy = objectMapper.createArrayNode();
            for (JsonNode elem : node) {
                copy.add(maskJson(elem, objectMapper));
            }
            return copy;
        }
        if (node.isObject()) {
            ObjectNode copy = objectMapper.createObjectNode();
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String key = entry.getKey();
                JsonNode val = entry.getValue();
                if (val != null && val.isValueNode() && !val.isNull()) {
                    String sensitiveTag = sensitiveJsonKeyTag(key);
                    if (sensitiveTag != null && !val.asText().isBlank()) {
                        copy.put(key, sensitiveTag);
                        continue;
                    }
                }
                copy.set(key, maskJson(val, objectMapper));
            }
            return copy;
        }
        return node.deepCopy();
    }

    private static String sensitiveJsonKeyTag(String key) {
        if (key == null) {
            return null;
        }
        String deaccented = Normalizer.normalize(key, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');
        String normalized = deaccented.replaceAll("[^a-zA-Z0-9]", "").toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "dob", "dateofbirth", "birthday", "ngaysinh" -> "[DOB]";
            case "gender", "sex", "gioitinh" -> "[GENDER]";
            case "studentid", "lmsuserid", "mssv", "mahocvien", "masinhvien" -> "[STUDENT_ID]";
            case "bankaccount", "accountnumber", "accountno", "stk", "sotaikhoan" -> "[BANK_ACCOUNT]";
            case "email", "mail" -> "[EMAIL]";
            case "phone", "phonenumber", "sdt", "sodienthoai", "mobile", "tel" -> "[PHONE]";
            case "cccd", "cmnd", "nationalid", "socccd", "socmnd" -> "[ID]";
            case "passport", "hochieu", "sohochieu" -> "[PASSPORT]";
            case "taxid", "mst", "masothue" -> "[TAX_ID]";
            case "password", "passwd", "pwd", "matkhau" -> "[PASSWORD]";
            case "fullname", "hoten", "candidatename" -> CANDIDATE_NAME_PLACEHOLDER;
            case "address", "diachi", "streetaddress" -> "[ADDRESS_DETAIL]";
            default -> null;
        };
    }

    /**
     * Replaces occurrences of the candidate's real name with a pseudonym placeholder before sending to the AI model.
     */
    public static String pseudonymizeName(String input, String realName, String placeholder) {
        if (input == null || input.isEmpty() || realName == null || realName.isBlank()) {
            return input;
        }
        String trimmedName = realName.trim();
        if (trimmedName.length() < 2) {
            return input;
        }
        String effectivePlaceholder = (placeholder == null || placeholder.isBlank())
                ? CANDIDATE_NAME_PLACEHOLDER
                : placeholder;
        Pattern namePattern = Pattern.compile(Pattern.quote(trimmedName), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        String replaced = namePattern.matcher(input).replaceAll(Matcher.quoteReplacement(effectivePlaceholder));

        // Also match accent-stripped form (e.g., "Nguyen Van An" when fullName is "Nguyễn Văn An")
        String unaccentedName = stripAccents(trimmedName);
        if (!unaccentedName.equalsIgnoreCase(trimmedName) && unaccentedName.length() >= 3) {
            Pattern unaccentedPattern = Pattern.compile(
                    "(?<!\\p{L})" + Pattern.quote(unaccentedName) + "(?!\\p{L})",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            replaced = unaccentedPattern.matcher(replaced).replaceAll(Matcher.quoteReplacement(effectivePlaceholder));
        }
        return replaced;
    }

    private static String stripAccents(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');
    }

    /**
     * Restores the candidate's real name in the AI model output before returning it to the user.
     */
    public static String depseudonymizeName(String output, String realName, String placeholder) {
        if (output == null || output.isEmpty() || realName == null || realName.isBlank()) {
            return output;
        }
        String effectivePlaceholder = (placeholder == null || placeholder.isBlank())
                ? CANDIDATE_NAME_PLACEHOLDER
                : placeholder;
        return output.replace(effectivePlaceholder, realName.trim());
    }
}
