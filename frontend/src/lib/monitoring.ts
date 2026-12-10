import * as Sentry from "@sentry/react";
import { useEffect, type ErrorInfo } from "react";
import {
  createRoutesFromChildren,
  matchRoutes,
  useLocation,
  useNavigationType,
} from "react-router-dom";
import {
  sanitizeBreadcrumb,
  sanitizeRecord,
  sanitizeSentryEvent,
  scrubPiiText,
  setActiveSensitiveValues,
} from "./monitoringSanitizer";

let isInitialized = false;
let isEnabled = false;

function parseSampleRate(rawValue: string | undefined, fallback = 0.1): number {
  if (!rawValue) return fallback;
  const parsed = Number(rawValue);
  if (!Number.isFinite(parsed)) return fallback;
  return Math.min(1, Math.max(0, parsed));
}

export interface MonitoringConfigSummary {
  enabled: boolean;
  environment: string;
  release: string | undefined;
}

export function getMonitoringConfigSummary(): MonitoringConfigSummary {
  const environment =
    import.meta.env.VITE_SENTRY_ENVIRONMENT?.trim() || import.meta.env.MODE || "development";
  const release = import.meta.env.VITE_APP_RELEASE?.trim() || undefined;
  return {
    enabled: isEnabled,
    environment,
    release,
  };
}

export function isMonitoringEnabled(): boolean {
  return isEnabled;
}

/**
 * Khởi tạo Sentry RUM & Error Tracking cho toàn bộ Frontend.
 * - Tự động bắt window.onerror và unhandledrejection qua globalHandlersIntegration.
 * - Tắt hoàn toàn gửi PII mặc định và lọc toàn bộ event/breadcrumb trước khi rời trình duyệt.
 */
export function initMonitoring(): void {
  if (isInitialized) return;
  isInitialized = true;

  const dsn = import.meta.env.VITE_SENTRY_DSN?.trim();
  if (!dsn) {
    isEnabled = false;
    return;
  }

  const environment =
    import.meta.env.VITE_SENTRY_ENVIRONMENT?.trim() || import.meta.env.MODE || "development";
  const release = import.meta.env.VITE_APP_RELEASE?.trim() || undefined;
  const tracesSampleRate = parseSampleRate(import.meta.env.VITE_SENTRY_TRACES_SAMPLE_RATE, 0.1);

  Sentry.init({
    dsn,
    environment,
    release,
    dataCollection: {
      userInfo: false,
      cookies: false,
      httpHeaders: false,
      httpBodies: [],
      urlQueryParams: false,
      stackFrameVariables: false,
    },
    maxBreadcrumbs: 30,
    tracesSampleRate,
    tracePropagationTargets: [/^\//],
    integrations: [
      Sentry.reactRouterBrowserTracingIntegration({
        useEffect,
        useLocation,
        useNavigationType,
        createRoutesFromChildren,
        matchRoutes,
      }),
      Sentry.globalHandlersIntegration({
        onerror: true,
        onunhandledrejection: true,
      }),
      Sentry.breadcrumbsIntegration({
        dom: { serializeAttribute: ["data-testid", "aria-label"] },
        fetch: true,
        history: true,
        sentry: true,
        xhr: true,
      }),
    ],
    beforeSend(event) {
      return sanitizeSentryEvent(event);
    },
    beforeSendTransaction(event) {
      return sanitizeSentryEvent(event);
    },
    beforeBreadcrumb(breadcrumb) {
      return sanitizeBreadcrumb(breadcrumb);
    },
  });

  Sentry.setTag("app", "rikkei-jobs-frontend");
  isEnabled = true;
}

/**
 * Gắn thẻ vai trò không định danh (CANDIDATE, HR, MENTOR, STAFF, ADMIN)
 * và đăng ký thông tin cá nhân vào bộ lọc cục bộ để che nếu lỡ xuất hiện trong message lỗi.
 */
export function syncMonitoringUserContext(
  user: { id?: string | null; email?: string | null; fullName?: string | null; role?: string | null } | null
): void {
  setActiveSensitiveValues(user ? [user.id, user.email, user.fullName] : []);
  if (!isEnabled) return;
  Sentry.setTag("user_role", user?.role ? user.role.trim().toUpperCase() : "anonymous");
}

/**
 * Gửi lỗi đã được ErrorBoundary bắt kèm componentStack (đã làm sạch PII).
 */
export function captureReactBoundaryError(
  error: unknown,
  errorInfo?: ErrorInfo,
  extra?: Record<string, unknown>
): string | undefined {
  if (!isEnabled) return undefined;

  const safeExtra = extra ? (sanitizeRecord(extra) as Record<string, unknown>) : undefined;
  const safeComponentStack = errorInfo?.componentStack
    ? scrubPiiText(errorInfo.componentStack)
    : undefined;

  return Sentry.captureException(error, {
    tags: { error_mechanism: "react_error_boundary" },
    contexts: safeComponentStack
      ? {
          react: {
            componentStack: safeComponentStack,
          },
        }
      : undefined,
    extra: safeExtra,
  });
}

export { Sentry };
