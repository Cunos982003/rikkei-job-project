import type { Breadcrumb, ErrorEvent, Event } from "@sentry/react";

const REDACTED = "[REDACTED]";
const REDACTED_EMAIL = "[REDACTED_EMAIL]";
const REDACTED_PHONE = "[REDACTED_PHONE]";
const REDACTED_JWT = "[REDACTED_JWT]";

const SENSITIVE_KEY_NAMES = new Set([
  "email",
  "phone",
  "phonenumber",
  "mobile",
  "fullname",
  "firstname",
  "lastname",
  "username",
  "name",
  "password",
  "newpassword",
  "oldpassword",
  "confirmpassword",
  "passwordhash",
  "token",
  "accesstoken",
  "refreshtoken",
  "streamtoken",
  "ticket",
  "secret",
  "authorization",
  "cookie",
  "cookies",
  "set-cookie",
  "x-user-id",
  "x-user-role",
  "x-company-id",
  "x-service-key",
  "x-internal-service-token",
  "ip",
  "ip_address",
  "ipaddress",
  "address",
  "dob",
  "dateofbirth",
  "studentid",
  "lmsuserid",
  "userid",
  "avatarurl",
  "citizenid",
  "cccd",
  "cmnd",
]);

const SENSITIVE_QUERY_PARAMS = new Set([
  "token",
  "ticket",
  "code",
  "streamtoken",
  "email",
  "phone",
  "password",
  "secret",
  "key",
  "auth",
  "accesstoken",
  "refreshtoken",
  "userid",
]);

const SENSITIVE_PATH_PATTERNS: Array<[RegExp, string]> = [
  [/(\/p\/)[^/?#]+/gi, `$1${REDACTED}`],
  [/(\/evaluate\/)[^/?#]+/gi, `$1${REDACTED}`],
];

const EMAIL_PATTERN = /\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b/g;
const JWT_PATTERN = /\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]*/g;
const BEARER_PATTERN = /\bBearer\s+[A-Za-z0-9\-._~+/]+=*/gi;
const VN_PHONE_PATTERN = /(?:\+84|84|0)(?:3|5|7|8|9)(?:[\s.-]?\d){8}\b/g;
const KEY_VALUE_SECRET_PATTERN =
  /((?:password|secret|token|ticket|accessToken|refreshToken|authorization|x-user-id|x-service-key|email|phone|fullName|studentId|lmsUserId)\s*[:=]\s*)("[^"]*"|'[^']*'|[^\s,&;}\]]+)/gi;

const activeSensitiveValues = new Set<string>();

/**
 * Đăng ký các giá trị định danh của phiên hiện tại (chỉ giữ trong RAM phía client)
 * để tự động che nếu chúng lỡ xuất hiện trong thông báo lỗi tự do.
 */
export function setActiveSensitiveValues(values: Array<string | null | undefined>): void {
  activeSensitiveValues.clear();
  for (const raw of values) {
    const trimmed = raw?.trim();
    if (trimmed && trimmed.length >= 4) {
      activeSensitiveValues.add(trimmed);
    }
  }
}

function isSensitiveKey(key: string): boolean {
  const normalized = key.trim().toLowerCase().replace(/[^a-z0-9-]/g, "");
  const normalizedWithDashes = key.trim().toLowerCase();
  return SENSITIVE_KEY_NAMES.has(normalized) || SENSITIVE_KEY_NAMES.has(normalizedWithDashes);
}

/**
 * Che thông tin định danh cá nhân (PII) và token nhạy cảm trong chuỗi văn bản tự do.
 */
export function scrubPiiText(input: string): string {
  if (!input) return input;
  let result = input
    .replace(BEARER_PATTERN, `Bearer ${REDACTED}`)
    .replace(JWT_PATTERN, REDACTED_JWT)
    .replace(EMAIL_PATTERN, REDACTED_EMAIL)
    .replace(VN_PHONE_PATTERN, REDACTED_PHONE)
    .replace(KEY_VALUE_SECRET_PATTERN, `$1${REDACTED}`);

  for (const sensitive of activeSensitiveValues) {
    if (result.includes(sensitive)) {
      result = result.split(sensitive).join(REDACTED);
    }
  }
  return result;
}

/**
 * Làm sạch URL: che token trên path (/p/:token, /evaluate/:token) và query string nhạy cảm.
 */
export function sanitizeUrl(rawUrl: string): string {
  if (!rawUrl) return rawUrl;

  const isAbsolute = /^[a-zA-Z][a-zA-Z\d+\-.]*:\/\//.test(rawUrl);
  try {
    const parsed = isAbsolute ? new URL(rawUrl) : new URL(rawUrl, "https://rikkei.local");

    for (const [pattern, replacement] of SENSITIVE_PATH_PATTERNS) {
      parsed.pathname = parsed.pathname.replace(pattern, replacement);
    }

    for (const key of Array.from(parsed.searchParams.keys())) {
      const normalizedKey = key.trim().toLowerCase();
      if (SENSITIVE_QUERY_PARAMS.has(normalizedKey)) {
        parsed.searchParams.set(key, REDACTED);
      } else {
        const currentValue = parsed.searchParams.get(key);
        if (currentValue) {
          parsed.searchParams.set(key, scrubPiiText(currentValue));
        }
      }
    }

    if (isAbsolute) {
      return `${parsed.origin}${parsed.pathname}${parsed.search}${parsed.hash}`;
    }
    return `${parsed.pathname}${parsed.search}${parsed.hash}`;
  } catch {
    let cleaned = rawUrl;
    for (const [pattern, replacement] of SENSITIVE_PATH_PATTERNS) {
      cleaned = cleaned.replace(pattern, replacement);
    }
    return scrubPiiText(cleaned);
  }
}

/**
 * Đệ quy làm sạch object/array: xóa giá trị của key nhạy cảm và scrub chuỗi còn lại.
 */
export function sanitizeRecord(value: unknown, depth = 0): unknown {
  if (value == null) return value;
  if (depth > 5) return "[TRUNCATED]";

  if (typeof value === "string") {
    return scrubPiiText(value);
  }
  if (typeof value === "number" || typeof value === "boolean") {
    return value;
  }
  if (Array.isArray(value)) {
    return value.map((item) => sanitizeRecord(item, depth + 1));
  }
  if (typeof value === "object") {
    const output: Record<string, unknown> = {};
    for (const [key, entryValue] of Object.entries(value as Record<string, unknown>)) {
      if (isSensitiveKey(key)) {
        output[key] = REDACTED;
      } else if (key.toLowerCase() === "url" && typeof entryValue === "string") {
        output[key] = sanitizeUrl(entryValue);
      } else {
        output[key] = sanitizeRecord(entryValue, depth + 1);
      }
    }
    return output;
  }
  return String(value);
}

/**
 * Làm sạch breadcrumb trước khi SDK lưu vào hàng đợi gửi lỗi.
 */
export function sanitizeBreadcrumb(breadcrumb: Breadcrumb): Breadcrumb | null {
  // Không lưu breadcrumb nhập liệu form hoặc console để tránh rò rỉ dữ liệu ứng viên/HR
  if (breadcrumb.category === "ui.input" || breadcrumb.category === "console") {
    return null;
  }

  const next: Breadcrumb = { ...breadcrumb };
  if (typeof next.message === "string") {
    next.message = scrubPiiText(next.message);
  }

  if (next.data && typeof next.data === "object") {
    const cleanedData: Record<string, unknown> = {};
    for (const [key, val] of Object.entries(next.data)) {
      if (isSensitiveKey(key)) {
        cleanedData[key] = REDACTED;
      } else if (
        (key === "url" || key === "from" || key === "to") &&
        typeof val === "string"
      ) {
        cleanedData[key] = sanitizeUrl(val);
      } else {
        cleanedData[key] = sanitizeRecord(val, 1);
      }
    }
    next.data = cleanedData;
  }

  return next;
}

/**
 * Làm sạch toàn bộ payload Sentry Event trước khi gửi khỏi trình duyệt (beforeSend / beforeSendTransaction).
 */
export function sanitizeSentryEvent<T extends ErrorEvent | Event>(event: T): T {
  const sanitized: T = { ...event };

  // Tuyệt đối không gửi thông tin user định danh (id, email, username, ip_address)
  delete sanitized.user;

  if (typeof sanitized.message === "string") {
    sanitized.message = scrubPiiText(sanitized.message);
  }

  if (typeof sanitized.transaction === "string") {
    sanitized.transaction = sanitizeUrl(sanitized.transaction);
  }

  if (sanitized.request) {
    const req = { ...sanitized.request };
    if (typeof req.url === "string") {
      req.url = sanitizeUrl(req.url);
    }
    if (typeof req.query_string === "string") {
      req.query_string = scrubPiiText(req.query_string);
    } else if (Array.isArray(req.query_string)) {
      req.query_string = req.query_string.map(([k, v]) => [
        k,
        SENSITIVE_QUERY_PARAMS.has(k.toLowerCase()) ? REDACTED : scrubPiiText(v),
      ]);
    }
    delete req.cookies;
    delete req.data;
    delete req.env;
    if (req.headers) {
      const safeHeaders: Record<string, string> = {};
      for (const [headerName, headerValue] of Object.entries(req.headers)) {
        if (!isSensitiveKey(headerName)) {
          safeHeaders[headerName] = scrubPiiText(headerValue);
        }
      }
      req.headers = safeHeaders;
    }
    sanitized.request = req;
  }

  if (sanitized.exception?.values) {
    sanitized.exception = {
      ...sanitized.exception,
      values: sanitized.exception.values.map((ex) => ({
        ...ex,
        value: typeof ex.value === "string" ? scrubPiiText(ex.value) : ex.value,
        stacktrace: ex.stacktrace?.frames
          ? {
              ...ex.stacktrace,
              frames: ex.stacktrace.frames.map((frame) => ({
                ...frame,
                filename:
                  typeof frame.filename === "string"
                    ? sanitizeUrl(frame.filename)
                    : frame.filename,
                abs_path:
                  typeof frame.abs_path === "string"
                    ? sanitizeUrl(frame.abs_path)
                    : frame.abs_path,
              })),
            }
          : ex.stacktrace,
      })),
    };
  }

  if (Array.isArray(sanitized.breadcrumbs)) {
    sanitized.breadcrumbs = sanitized.breadcrumbs
      .map((bc) => sanitizeBreadcrumb(bc))
      .filter((bc): bc is Breadcrumb => bc !== null);
  }

  if (sanitized.extra) {
    sanitized.extra = sanitizeRecord(sanitized.extra) as Record<string, unknown>;
  }

  if (sanitized.tags) {
    const safeTags: NonNullable<Event["tags"]> = {};
    for (const [key, val] of Object.entries(sanitized.tags)) {
      if (!isSensitiveKey(key) && val !== undefined) {
        safeTags[key] = typeof val === "string" ? scrubPiiText(val) : val;
      }
    }
    sanitized.tags = safeTags;
  }

  if (sanitized.contexts) {
    sanitized.contexts = sanitizeRecord(sanitized.contexts) as typeof sanitized.contexts;
  }

  return sanitized;
}
