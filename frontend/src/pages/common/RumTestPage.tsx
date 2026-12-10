import { useState } from "react";
import { AlertTriangle, Bug, ShieldCheck, Zap } from "lucide-react";
import { toast } from "sonner";
import { Button } from "../../components/common/Button";
import { getMonitoringConfigSummary } from "../../lib/monitoring";

function CrashDuringRender(): never {
  throw new Error("[FE-01 Test] Lỗi render React component bị bắt bởi ErrorBoundary");
}

export function RumTestPage() {
  const [shouldCrash, setShouldCrash] = useState(false);
  const summary = getMonitoringConfigSummary();

  if (shouldCrash) {
    return <CrashDuringRender />;
  }

  const triggerWindowError = () => {
    toast.info("Đã kích hoạt lỗi đồng bộ ngoài React (window.onerror)...");
    window.setTimeout(() => {
      throw new Error("[FE-01 Test] Lỗi runtime uncaught qua window.onerror");
    }, 0);
  };

  const triggerUnhandledRejection = () => {
    toast.info("Đã kích hoạt Promise rejection không được bắt (unhandledrejection)...");
    void Promise.reject(new Error("[FE-01 Test] Lỗi Promise rejection chưa được xử lý"));
  };

  const triggerPiiRedactionTest = () => {
    toast.info("Đã gửi lỗi chứa PII mẫu để kiểm tra bộ lọc ẩn danh...");
    window.setTimeout(() => {
      throw new Error(
        "[FE-01 Test PII] Lỗi của ứng viên test.pii@rikkei.vn SĐT 0987654321 Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0In0.sig"
      );
    }, 0);
  };

  return (
    <div className="min-h-screen bg-slate-50 py-10 px-4">
      <div className="mx-auto max-w-2xl rounded-xl border border-border bg-surface p-6 shadow-xs space-y-6">
        <div className="flex items-start gap-3">
          <div className="rounded-lg bg-primary-light p-2.5 text-primary">
            <Bug className="h-5 w-5" />
          </div>
          <div>
            <h1 className="text-lg font-bold text-foreground">
              Kiểm thử RUM &amp; Bắt lỗi Runtime (FE-01)
            </h1>
            <p className="mt-1 text-sm text-muted">
              Trang kiểm thử nội bộ chỉ hiển thị khi bật cờ{" "}
              <code className="rounded bg-slate-100 px-1.5 py-0.5 text-xs">
                VITE_ENABLE_RUM_TEST=true
              </code>
              .
            </p>
          </div>
        </div>

        <div className="rounded-lg border border-border bg-slate-50 p-4 text-xs space-y-1.5">
          <div className="flex items-center gap-2 font-semibold text-foreground">
            <ShieldCheck className="h-4 w-4 text-primary" />
            <span>Trạng thái cấu hình Sentry hiện tại</span>
          </div>
          <p className="text-muted">
            Trạng thái:{" "}
            <strong className="text-foreground">
              {summary.enabled ? "Đã kích hoạt" : "Chưa bật (thiếu VITE_SENTRY_DSN)"}
            </strong>
          </p>
          <p className="text-muted">
            Environment: <strong className="text-foreground">{summary.environment}</strong>
          </p>
          <p className="text-muted">
            Release:{" "}
            <strong className="text-foreground font-mono">
              {summary.release ?? "(chưa đặt VITE_APP_RELEASE)"}
            </strong>
          </p>
        </div>

        <div className="grid gap-3 sm:grid-cols-2">
          <Button
            variant="danger"
            leftIcon={<AlertTriangle className="h-4 w-4" />}
            onClick={() => setShouldCrash(true)}
          >
            1. Ném lỗi ErrorBoundary
          </Button>

          <Button
            variant="danger"
            leftIcon={<Zap className="h-4 w-4" />}
            onClick={triggerWindowError}
          >
            2. Ném lỗi window.onerror
          </Button>

          <Button
            variant="outline"
            leftIcon={<Zap className="h-4 w-4" />}
            onClick={triggerUnhandledRejection}
          >
            3. Ném lỗi unhandledrejection
          </Button>

          <Button
            variant="secondary"
            leftIcon={<ShieldCheck className="h-4 w-4" />}
            onClick={triggerPiiRedactionTest}
          >
            4. Kiểm tra lọc PII trong lỗi
          </Button>
        </div>
      </div>
    </div>
  );
}

export default RumTestPage;
