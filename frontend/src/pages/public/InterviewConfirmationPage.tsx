import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { CalendarClock, CheckCircle2, Loader2, XCircle } from "lucide-react";
import { interviewsApi } from "../../api/endpoints/interviews.api";
import { resolveMeetRoomHref, isInternalMeetHref } from "../../features/interview-room/meetLinkUtils";
import { stripSensitiveQueryParam } from "../../utils/jobSafety";

type ConfirmationResult = {
  scheduleId: string;
  confirmationStatus: "NOT_REQUIRED" | "PENDING" | "CONFIRMED" | "DECLINED" | "EXPIRED";
  roundName: string;
  jobTitle: string;
  startAt: string;
  endAt: string;
  meetUrl?: string | null;
  message: string;
};

function formatVietnamTime(iso: string) {
  return new Date(iso).toLocaleString("vi-VN", {
    timeZone: "Asia/Ho_Chi_Minh",
    hour: "2-digit",
    minute: "2-digit",
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  });
}

export function InterviewConfirmationPage() {
  const [searchParams] = useSearchParams();
  const [token] = useState(() => searchParams.get("token")?.trim() || "");
  const [action] = useState<"CONFIRM" | "DECLINE">(() =>
    (searchParams.get("action") || "CONFIRM").toUpperCase() === "DECLINE" ? "DECLINE" : "CONFIRM"
  );

  useEffect(() => {
    stripSensitiveQueryParam("token");
  }, []);

  if (!token) {
    return (
      <div className="min-h-screen bg-background text-foreground flex items-center justify-center p-4">
        <div className="w-full max-w-lg rounded-2xl border border-border bg-surface p-6 shadow-md">
          <div className="flex flex-col items-center py-4 text-center">
            <XCircle className="h-12 w-12 text-danger mb-3" />
            <h1 className="text-xl font-bold text-foreground">Không thể xác nhận</h1>
            <p className="text-sm text-muted mt-2">
              Liên kết xác nhận không hợp lệ hoặc thiếu mã xác nhận.
            </p>
            <div className="mt-6 flex gap-3">
              <Link
                to="/candidate/interviews"
                className="rounded-lg bg-primary px-4 py-2 text-sm font-medium text-white hover:bg-primary-hover transition"
              >
                Xem lịch phỏng vấn
              </Link>
              <Link
                to="/login"
                className="rounded-lg border border-border bg-surface px-4 py-2 text-sm font-medium text-foreground hover:bg-slate-50 transition"
              >
                Đăng nhập
              </Link>
            </div>
          </div>
        </div>
      </div>
    );
  }

  return <InterviewConfirmationContent key={`${token}:${action}`} token={token} action={action} />;
}

function InterviewConfirmationContent({
  token,
  action,
}: {
  token: string;
  action: "CONFIRM" | "DECLINE";
}) {
  const [loading, setLoading] = useState(true);
  const [result, setResult] = useState<ConfirmationResult | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    let active = true;

    interviewsApi
      .confirmAttendance(token, action)
      .then((res) => {
        if (!active) return;
        setResult(res.data);
      })
      .catch((err: unknown) => {
        if (!active) return;
        const msg =
          (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data
            ?.message ||
          (err as { message?: string })?.message ||
          "Không thể xử lý xác nhận lịch phỏng vấn.";
        setErrorMessage(msg);
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, [token, action]);

  const isConfirmed = result?.confirmationStatus === "CONFIRMED";

  return (
    <div className="min-h-screen bg-background text-foreground flex items-center justify-center p-4">
      <div className="w-full max-w-lg rounded-2xl border border-border bg-surface p-6 shadow-md">
        {loading ? (
          <div className="flex flex-col items-center py-8 text-center">
            <Loader2 className="h-10 w-10 animate-spin text-primary mb-4" />
            <h1 className="text-lg font-semibold text-foreground">Đang xử lý xác nhận lịch phỏng vấn...</h1>
            <p className="text-sm text-muted mt-2">Vui lòng chờ trong giây lát.</p>
          </div>
        ) : errorMessage ? (
          <div className="flex flex-col items-center py-4 text-center">
            <XCircle className="h-12 w-12 text-danger mb-3" />
            <h1 className="text-xl font-bold text-foreground">Không thể xác nhận</h1>
            <p className="text-sm text-muted mt-2">{errorMessage}</p>
            <div className="mt-6 flex gap-3">
              <Link
                to="/candidate/interviews"
                className="rounded-lg bg-primary px-4 py-2 text-sm font-medium text-white hover:bg-primary-hover transition"
              >
                Xem lịch phỏng vấn
              </Link>
              <Link
                to="/login"
                className="rounded-lg border border-border bg-surface px-4 py-2 text-sm font-medium text-foreground hover:bg-slate-50 transition"
              >
                Đăng nhập
              </Link>
            </div>
          </div>
        ) : result ? (
          <div className="flex flex-col items-center py-2 text-center">
            {isConfirmed ? (
              <CheckCircle2 className="h-12 w-12 text-emerald-600 mb-3" />
            ) : (
              <CalendarClock className="h-12 w-12 text-amber-600 mb-3" />
            )}
            <h1 className="text-xl font-bold text-foreground">
              {isConfirmed ? "Đã xác nhận tham gia phỏng vấn" : "Đã từ chối tham gia phỏng vấn"}
            </h1>
            <p className="text-sm text-muted mt-2">{result.message}</p>

            <div className="w-full mt-5 rounded-xl border border-border bg-slate-50 p-4 text-left text-sm space-y-2">
              <div>
                <span className="text-muted">Vị trí: </span>
                <span className="font-medium text-foreground">{result.jobTitle}</span>
              </div>
              <div>
                <span className="text-muted">Vòng phỏng vấn: </span>
                <span className="font-medium text-foreground">{result.roundName}</span>
              </div>
              <div>
                <span className="text-muted">Thời gian: </span>
                <span className="font-medium text-foreground">
                  {formatVietnamTime(result.startAt)} - {formatVietnamTime(result.endAt)}
                </span>
              </div>
            </div>

            <div className="mt-6 flex flex-wrap justify-center gap-3">
              {isConfirmed && result.meetUrl && (() => {
                const safeMeetHref = resolveMeetRoomHref(result.meetUrl, result.scheduleId);
                if (!safeMeetHref || safeMeetHref === "#") return null;
                if (isInternalMeetHref(safeMeetHref)) {
                  return (
                    <Link
                      to={safeMeetHref}
                      className="rounded-lg bg-emerald-600 px-4 py-2 text-sm font-medium text-white hover:bg-emerald-700 transition"
                    >
                      Vào phòng phỏng vấn
                    </Link>
                  );
                }
                return (
                  <a
                    href={safeMeetHref}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="rounded-lg bg-emerald-600 px-4 py-2 text-sm font-medium text-white hover:bg-emerald-700 transition"
                  >
                    Vào phòng phỏng vấn
                  </a>
                );
              })()}
              <Link
                to="/candidate/interviews"
                className="rounded-lg border border-border bg-surface px-4 py-2 text-sm font-medium text-foreground hover:bg-slate-50 transition"
              >
                Quản lý lịch phỏng vấn
              </Link>
            </div>
          </div>
        ) : null}
      </div>
    </div>
  );
}
