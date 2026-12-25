/**
 * Chuẩn hóa thông báo lỗi trả về từ Backend / Axios / trình duyệt sang tiếng Việt thân thiện.
 */

const EXACT_TRANSLATIONS: Record<string, string> = {
  "this recruitment status transition is not allowed":
    "Không thể chuyển sang trạng thái tuyển dụng này theo quy trình hiện tại.",
  "access denied": "Bạn không có quyền thực hiện thao tác này.",
  forbidden: "Bạn không có quyền truy cập tài nguyên này.",
  unauthorized: "Phiên đăng nhập đã hết hạn hoặc bạn chưa được xác thực.",
  "bad request": "Dữ liệu yêu cầu không hợp lệ.",
  "not found": "Không tìm thấy dữ liệu yêu cầu.",
  conflict: "Dữ liệu đang bị xung đột hoặc đã tồn tại.",
  "internal server error": "Đã xảy ra sự cố trên hệ thống máy chủ, vui lòng thử lại sau.",
  "service unavailable": "Hệ thống đang tạm thời gián đoạn, vui lòng thử lại sau.",
  "gateway timeout": "Máy chủ phản hồi quá chậm, vui lòng thử lại sau.",
  "bad gateway": "Không thể kết nối tới dịch vụ xử lý, vui lòng thử lại sau.",
  "too many requests": "Bạn đã gửi quá nhiều yêu cầu, vui lòng thử lại sau ít phút.",
  "network error": "Không thể kết nối đến máy chủ. Vui lòng kiểm tra đường truyền mạng.",
  "failed to fetch": "Không thể kết nối đến máy chủ. Vui lòng kiểm tra đường truyền mạng.",
  "empty cv snapshot": "Không tìm thấy tệp CV đính kèm.",
  "invalid credentials": "Email hoặc mật khẩu không chính xác.",
  "invalid token": "Phiên xác thực không hợp lệ hoặc đã hết hạn.",
  "token expired": "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.",
  "user not found": "Không tìm thấy tài khoản người dùng.",
  "job not found": "Không tìm thấy tin tuyển dụng.",
  "company not found": "Không tìm thấy thông tin doanh nghiệp.",
  "application not found": "Không tìm thấy đơn ứng tuyển.",
  "recruitment not found": "Không tìm thấy hồ sơ tuyển dụng.",
  "candidate not found": "Không tìm thấy hồ sơ ứng viên.",
  "offer not found": "Không tìm thấy thư mời nhận việc.",
  "interview not found": "Không tìm thấy lịch phỏng vấn.",
  "notification not found": "Không tìm thấy thông báo.",
  "already applied": "Bạn đã ứng tuyển vị trí này trước đó.",
  "already exists": "Dữ liệu này đã tồn tại trên hệ thống.",
};

const PATTERN_TRANSLATIONS: Array<[RegExp, string]> = [
  [/status transition.*not allowed/i, "Không thể chuyển sang trạng thái này theo quy trình hiện tại."],
  [/cannot transition.*from\s+(\w+)\s+to\s+(\w+)/i, "Không thể chuyển trạng thái theo bước này."],
  [/invalid\s+status\s+transition/i, "Không thể chuyển trạng thái theo bước này."],
  [/timeout of \d+ms exceeded/i, "Yêu cầu vượt quá thời gian chờ, vui lòng thử lại."],
  [/request failed with status code 400/i, "Dữ liệu yêu cầu không hợp lệ hoặc sai định dạng."],
  [/request failed with status code 401/i, "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại."],
  [/request failed with status code 403/i, "Bạn không có quyền thực hiện thao tác này."],
  [/request failed with status code 404/i, "Không tìm thấy dữ liệu yêu cầu."],
  [/request failed with status code 409/i, "Dữ liệu đã tồn tại hoặc đang bị xung đột trạng thái."],
  [/request failed with status code 422/i, "Không thể thực hiện thao tác do vi phạm điều kiện nghiệp vụ."],
  [/request failed with status code 429/i, "Bạn đã gửi quá nhiều yêu cầu, vui lòng thử lại sau ít phút."],
  [/request failed with status code 5\d\d/i, "Đã xảy ra sự cố trên hệ thống máy chủ, vui lòng thử lại sau."],
  [/not found/i, "Không tìm thấy dữ liệu yêu cầu."],
  [/access denied|permission denied|not authorized|unauthorized/i, "Bạn không có quyền thực hiện thao tác này."],
  [/already exists|duplicate/i, "Dữ liệu đã tồn tại trên hệ thống."],
  [/must not be (?:null|blank|empty)|is required/i, "Vui lòng điền đầy đủ thông tin bắt buộc."],
  [/invalid uuid|failed to convert/i, "Mã định danh không hợp lệ."],
];

const VIETNAMESE_DIACRITICS_REGEX =
  /[àáạảãâầấậẩẫăằắặẳẵèéẹẻẽêềếệểễìíịỉĩòóọỏõôồốộổỗơờớợởỡùúụủũưừứựửữỳýỵỷỹđÀÁẠẢÃÂẦẤẬẨẪĂẰẮẶẲẴÈÉẸẺẼÊỀẾỆỂỄÌÍỊỈĨÒÓỌỎÕÔỒỐỘỔỖƠỜỚỢỞỠÙÚỤỦŨƯỪỨỰỬỮỲÝỴỶỸĐ]/;

export function getDefaultMessageByStatus(status?: number): string {
  switch (status) {
    case 400:
      return "Dữ liệu yêu cầu không hợp lệ hoặc sai định dạng.";
    case 401:
      return "Phiên đăng nhập đã hết hạn hoặc bạn chưa được xác thực.";
    case 403:
      return "Bạn không có quyền thực hiện thao tác này.";
    case 404:
      return "Không tìm thấy dữ liệu yêu cầu hoặc dữ liệu đã bị xóa.";
    case 409:
      return "Dữ liệu đã tồn tại hoặc đang bị xung đột trạng thái.";
    case 422:
      return "Không thể thực hiện thao tác do vi phạm điều kiện nghiệp vụ.";
    case 429:
      return "Bạn đã gửi quá nhiều yêu cầu. Vui lòng thử lại sau ít phút.";
    case 500:
    case 502:
    case 503:
    case 504:
      return "Đã xảy ra sự cố trên hệ thống máy chủ, vui lòng thử lại sau.";
    default:
      return "Đã xảy ra lỗi không xác định, vui lòng thử lại sau.";
  }
}

/**
 * Trả về thông báo tiếng Việt nếu chuỗi đầu vào là tiếng Anh kỹ thuật/mặc định.
 * Nếu chuỗi đã là tiếng Việt (có dấu tiếng Việt), giữ nguyên hoàn toàn.
 */
export function localizeErrorMessage(raw?: string | null, status?: number): string {
  const trimmed = (raw ?? "").trim();
  if (!trimmed) {
    return getDefaultMessageByStatus(status);
  }
  if (VIETNAMESE_DIACRITICS_REGEX.test(trimmed)) {
    return trimmed;
  }

  const lower = trimmed.toLowerCase().replace(/[.!]+$/, "").trim();
  if (EXACT_TRANSLATIONS[lower]) {
    return EXACT_TRANSLATIONS[lower];
  }

  for (const [pattern, viText] of PATTERN_TRANSLATIONS) {
    if (pattern.test(trimmed)) {
      return viText;
    }
  }

  // Nếu là thông báo thuần tiếng Anh kỹ thuật từ Spring/HTTP (chỉ ASCII, có >= 2 từ), rơi về thông báo tiếng Việt theo mã HTTP
  if (/^[\x20-\x7E]+$/.test(trimmed) && trimmed.split(/\s+/).length >= 2) {
    return getDefaultMessageByStatus(status);
  }

  return trimmed;
}
