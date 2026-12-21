import React, { useCallback, useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import {
  Activity,
  BarChart3,
  Sparkles,
  Server,
  FileText,
  Compass,
  BellRing,
  ExternalLink,
  RefreshCw,
  Loader2,
  AlertTriangle,
} from "lucide-react";
import { Button } from "../../components/common/Button";
import apiClient from "../../api/client";

type MonitoringTabKey = "vps-ops" | "app-api" | "dash-01" | "dash-04" | "loki" | "explore" | "alerts";

interface MonitoringTab {
  key: MonitoringTabKey;
  label: string;
  path: string;
  group: "dashboard" | "investigate";
  icon: React.ComponentType<{ className?: string }>;
}

const DEFAULT_TEMPO_PATH =
  "/explore?schemaVersion=1&panes=%7B%22a%22%3A%7B%22datasource%22%3A%22tempo%22%2C%22queries%22%3A%5B%7B%22refId%22%3A%22A%22%2C%22datasource%22%3A%7B%22type%22%3A%22tempo%22%2C%22uid%22%3A%22tempo%22%7D%2C%22queryType%22%3A%22traceqlSearch%22%7D%5D%2C%22range%22%3A%7B%22from%22%3A%22now-1h%22%2C%22to%22%3A%22now%22%7D%7D%7D";

const MONITORING_TABS: MonitoringTab[] = [
  {
    key: "vps-ops",
    label: "VPS Overview",
    path: "/d/rikkei-vps-ops",
    group: "dashboard",
    icon: Server,
  },
  {
    key: "app-api",
    label: "Application & API",
    path: "/d/rikkei-app-api",
    group: "dashboard",
    icon: Activity,
  },
  {
    key: "dash-01",
    label: "Database & JVM",
    path: "/d/rikkei-system-overview",
    group: "dashboard",
    icon: BarChart3,
  },
  {
    key: "dash-04",
    label: "AI & Quota",
    path: "/d/rikkei-ai-quota",
    group: "dashboard",
    icon: Sparkles,
  },
  {
    key: "loki",
    label: "Centralized Logs",
    path: "/d/rikkei-loki-logs",
    group: "investigate",
    icon: FileText,
  },
  {
    key: "explore",
    label: "Explore",
    path: DEFAULT_TEMPO_PATH,
    group: "investigate",
    icon: Compass,
  },
  {
    key: "alerts",
    label: "Alert Rules",
    path: "/alerting/list",
    group: "investigate",
    icon: BellRing,
  },
];

// Same-origin subpath /grafana để đi qua Nginx auth_request + cookie JWT SSO
const GRAFANA_BASE_URL = "/grafana";
const SESSION_RENEW_INTERVAL_MS = 4 * 60 * 60 * 1000;
const SLOW_LOAD_TIMEOUT_MS = 15_000;
const POST_LOAD_SETTLE_MS = 350;

export const AdminMonitoringPage: React.FC = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const iframeRef = useRef<HTMLIFrameElement | null>(null);
  const settleTimerRef = useRef<number | null>(null);
  const [reloadNonce, setReloadNonce] = useState(0);
  const [tempoSubPath, setTempoSubPath] = useState<string>(DEFAULT_TEMPO_PATH);
  const [iframeLoading, setIframeLoading] = useState(true);
  const [loadProgress, setLoadProgress] = useState(12);
  const [slowLoad, setSlowLoad] = useState(false);
  const [firingAlertCount, setFiringAlertCount] = useState(0);
  const [sessionState, setSessionState] = useState<"loading" | "ready" | "error">("loading");

  const clearSettleTimer = useCallback(() => {
    if (settleTimerRef.current !== null) {
      window.clearTimeout(settleTimerRef.current);
      settleTimerRef.current = null;
    }
  }, []);

  useEffect(() => clearSettleTimer, [clearSettleTimer]);

  const startIframeLoading = useCallback(() => {
    clearSettleTimer();
    setIframeLoading(true);
    setSlowLoad(false);
    setLoadProgress(35);
  }, [clearSettleTimer]);

  const handleIframeLoad = useCallback(() => {
    setLoadProgress(100);
    setSlowLoad(false);
    clearSettleTimer();
    settleTimerRef.current = window.setTimeout(() => {
      setIframeLoading(false);
      settleTimerRef.current = null;
    }, POST_LOAD_SETTLE_MS);
  }, [clearSettleTimer]);

  const retryGrafanaSession = useCallback(async () => {
    clearSettleTimer();
    setSessionState("loading");
    setIframeLoading(true);
    setSlowLoad(false);
    setLoadProgress(12);
    try {
      await apiClient.post("/monitoring/session");
      setSessionState("ready");
      setLoadProgress(35);
    } catch {
      setSessionState("error");
    }
  }, [clearSettleTimer]);

  useEffect(() => {
    let active = true;
    apiClient
      .post("/monitoring/session")
      .then(() => {
        if (active) {
          setSessionState("ready");
          setLoadProgress((prev) => Math.max(prev, 35));
        }
      })
      .catch(() => {
        if (active) setSessionState("error");
      });
    return () => {
      active = false;
    };
  }, []);

  // Thanh tiến trình mượt theo 2 pha (SSO -> Grafana iframe) + phát hiện tải chậm sau 15s
  const isShowingLoader =
    sessionState === "loading" || (sessionState === "ready" && iframeLoading);

  useEffect(() => {
    if (!isShowingLoader) return;

    const targetCap = sessionState === "loading" ? 32 : 90;
    const progressTimer = window.setInterval(() => {
      setLoadProgress((prev) => {
        if (prev >= targetCap) return prev;
        const step = Math.max(1, Math.ceil((targetCap - prev) * 0.18));
        return Math.min(targetCap, prev + step);
      });
    }, 350);

    const slowTimer = window.setTimeout(() => {
      setSlowLoad(true);
    }, SLOW_LOAD_TIMEOUT_MS);

    return () => {
      window.clearInterval(progressTimer);
      window.clearTimeout(slowTimer);
    };
  }, [isShowingLoader, sessionState, reloadNonce]);

  // Gia hạn cookie Grafana SSO định kỳ khi treo màn hình lâu hoặc quay lại tab
  useEffect(() => {
    if (sessionState !== "ready") return;
    const renew = () => {
      void apiClient.post("/monitoring/session").catch(() => {});
    };
    const intervalId = window.setInterval(renew, SESSION_RENEW_INTERVAL_MS);
    const onVisibilityChange = () => {
      if (document.visibilityState === "visible") {
        renew();
      }
    };
    document.addEventListener("visibilitychange", onVisibilityChange);
    return () => {
      window.clearInterval(intervalId);
      document.removeEventListener("visibilitychange", onVisibilityChange);
    };
  }, [sessionState]);

  // Lấy số Alert đang firing từ Grafana Alertmanager (cùng SSO cookie)
  useEffect(() => {
    if (sessionState !== "ready") return;
    let active = true;
    const fetchFiringAlerts = async () => {
      try {
        const res = await fetch(
          `${GRAFANA_BASE_URL}/api/alertmanager/grafana/api/v2/alerts?active=true&silenced=false&inhibited=false`,
          { credentials: "same-origin" },
        );
        if (!res.ok) return;
        const data: unknown = await res.json();
        if (active && Array.isArray(data)) {
          setFiringAlertCount(data.length);
        }
      } catch {
        // Bỏ qua nếu Grafana đang khởi động
      }
    };
    void fetchFiringAlerts();
    const intervalId = window.setInterval(() => void fetchFiringAlerts(), 60_000);
    return () => {
      active = false;
      window.clearInterval(intervalId);
    };
  }, [sessionState]);

  const paramTab = searchParams.get("tab") as MonitoringTabKey | null;
  const activeTab =
    MONITORING_TABS.find((t) => t.key === paramTab) ?? MONITORING_TABS[0];

  const activeSubPath = activeTab.key === "explore" ? tempoSubPath : activeTab.path;
  const separator = activeSubPath.includes("?") ? "&" : "?";
  const embedUrl = `${GRAFANA_BASE_URL}${activeSubPath}${separator}kiosk`;
  const externalUrl = `${GRAFANA_BASE_URL}${activeSubPath}`;

  useEffect(() => {
    if (sessionState !== "ready") return;
    const timer = window.setInterval(() => {
      try {
        const loc = iframeRef.current?.contentWindow?.location;
        if (!loc) return;
        const { pathname, search } = loc;
        if (pathname.startsWith(`${GRAFANA_BASE_URL}/explore`)) {
          const hasKiosk = /(?:^|[?&])kiosk(?:=|&|$)/.test(search);
          if (activeTab.key !== "explore" || !hasKiosk) {
            const subPath = pathname.slice(GRAFANA_BASE_URL.length) + search;
            const cleaned = subPath.replace(/([?&])kiosk(=[^&]*)?(&|$)/, (_, prefix, _val, suffix) =>
              suffix === "&" ? prefix : "",
            );
            setTempoSubPath(cleaned || DEFAULT_TEMPO_PATH);
            startIframeLoading();
            setSearchParams({ tab: "explore" });
            setReloadNonce((n) => n + 1);
          }
        }
      } catch {
        // Bỏ qua nếu iframe chưa sẵn sàng
      }
    }, 250);
    return () => window.clearInterval(timer);
  }, [activeTab.key, sessionState, setSearchParams, startIframeLoading]);

  const handleSelectTab = (key: MonitoringTabKey) => {
    if (key === "explore" && activeTab.key === "explore") {
      setTempoSubPath(DEFAULT_TEMPO_PATH);
    }
    startIframeLoading();
    setSearchParams({ tab: key });
    setReloadNonce((n) => n + 1);
  };

  const handleReloadFrame = () => {
    startIframeLoading();
    setReloadNonce((n) => n + 1);
  };

  const dashboardTabs = MONITORING_TABS.filter((t) => t.group === "dashboard");
  const investigateTabs = MONITORING_TABS.filter((t) => t.group === "investigate");

  const renderTabButton = (tab: MonitoringTab) => {
    const Icon = tab.icon;
    const isActive = tab.key === activeTab.key;
    return (
      <button
        key={tab.key}
        type="button"
        onClick={() => handleSelectTab(tab.key)}
        className={
          isActive
            ? "inline-flex items-center gap-1.5 rounded-lg border border-primary bg-primary-light px-3 py-1.5 text-xs font-semibold text-primary cursor-pointer"
            : "inline-flex items-center gap-1.5 rounded-lg border border-border bg-surface px-3 py-1.5 text-xs font-medium text-muted hover:text-foreground cursor-pointer"
        }
      >
        <Icon className="h-3.5 w-3.5" />
        <span>{tab.label}</span>
        {tab.key === "alerts" && firingAlertCount > 0 && (
          <span className="ml-0.5 inline-flex min-w-[18px] items-center justify-center rounded-full bg-red-600 px-1.5 py-0.5 text-[10px] font-bold leading-none text-white">
            {firingAlertCount}
          </span>
        )}
      </button>
    );
  };

  return (
    <div className="w-full space-y-4">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground flex items-center gap-2.5">
            <Activity className="h-6 w-6 text-primary" />
            Giám sát hệ thống
          </h1>
          <p className="mt-1 text-sm text-muted">
            Theo dõi realtime tài nguyên VPS, JVM, AI Quota, Logs và cảnh báo ngay trong cổng Quản trị.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className="h-4 w-4" />}
            onClick={handleReloadFrame}
            disabled={sessionState !== "ready"}
          >
            Tải lại khung
          </Button>
          {sessionState === "ready" ? (
            <a
              href={externalUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-1.5 rounded-lg border border-primary bg-primary px-3 py-1.5 text-xs font-semibold text-white hover:bg-primary-hover transition-colors"
            >
              <ExternalLink className="h-3.5 w-3.5" />
              Mở tab mới
            </a>
          ) : (
            <span
              aria-disabled="true"
              className="inline-flex items-center gap-1.5 rounded-lg border border-primary/40 bg-primary/40 px-3 py-1.5 text-xs font-semibold text-white/80 cursor-not-allowed select-none"
            >
              <ExternalLink className="h-3.5 w-3.5" />
              Mở tab mới
            </span>
          )}
        </div>
      </div>

      {/* Tabs chuyển nhanh giữa các dashboard (nhóm Dashboards | Điều tra & Cảnh báo) */}
      <div className="flex flex-wrap items-center gap-2">
        {dashboardTabs.map(renderTabButton)}
        <span className="mx-1 text-sm font-semibold text-muted select-none" aria-hidden="true">
          |
        </span>
        {investigateTabs.map(renderTabButton)}
      </div>

      {/* Iframe nhúng Grafana */}
      <div className="relative overflow-hidden rounded-xl border border-border bg-background shadow-xs">
        {sessionState === "error" && (
          <div className="flex h-[calc(100vh-15rem)] min-h-[640px] flex-col items-center justify-center gap-3 text-sm text-muted">
            <p>Không thể khởi tạo phiên đăng nhập Grafana tự động.</p>
            <Button variant="outline" size="sm" onClick={() => void retryGrafanaSession()}>
              Thử lại
            </Button>
          </div>
        )}
        {sessionState !== "error" && (
          <div className="relative h-[calc(100vh-15rem)] min-h-[640px] w-full">
            {isShowingLoader && (
              <div className="absolute inset-0 z-10 flex flex-col justify-between bg-background/95 p-6 backdrop-blur-[2px]">
                {/* Nền Dashboard Skeleton */}
                <div className="space-y-4 opacity-50 pointer-events-none select-none" aria-hidden="true">
                  <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
                    {[0, 1, 2, 3].map((idx) => (
                      <div
                        key={idx}
                        className="h-24 rounded-xl border border-border bg-surface p-4 space-y-2.5 animate-pulse"
                      >
                        <div className="h-3 w-24 rounded bg-slate-200/80" />
                        <div className="h-7 w-16 rounded bg-slate-200/90" />
                      </div>
                    ))}
                  </div>
                  <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
                    <div className="h-56 rounded-xl border border-border bg-surface p-4 space-y-3 animate-pulse">
                      <div className="h-3.5 w-36 rounded bg-slate-200/80" />
                      <div className="h-40 rounded-lg bg-slate-100" />
                    </div>
                    <div className="h-56 rounded-xl border border-border bg-surface p-4 space-y-3 animate-pulse">
                      <div className="h-3.5 w-40 rounded bg-slate-200/80" />
                      <div className="h-40 rounded-lg bg-slate-100" />
                    </div>
                  </div>
                </div>

                {/* Hộp trạng thái + Progress bar 2 pha ở giữa */}
                <div className="pointer-events-auto absolute inset-0 flex items-center justify-center p-4">
                  <div className="w-full max-w-md rounded-2xl border border-border bg-surface/95 p-5 shadow-md space-y-3.5">
                    <div className="flex items-center justify-between gap-3">
                      <div className="flex items-center gap-2.5 min-w-0">
                        <Loader2 className="h-4 w-4 shrink-0 animate-spin text-primary" />
                        <span className="truncate text-sm font-semibold text-foreground">
                          {sessionState === "loading"
                            ? "Đang xác thực phiên Grafana SSO..."
                            : `Đang tải ${activeTab.label}...`}
                        </span>
                      </div>
                      <span className="font-mono text-xs font-bold tabular-nums text-primary shrink-0">
                        {loadProgress}%
                      </span>
                    </div>

                    <div
                      role="progressbar"
                      aria-label="Tiến trình tải bảng giám sát Grafana"
                      aria-valuemin={0}
                      aria-valuemax={100}
                      aria-valuenow={loadProgress}
                      className="h-2 w-full overflow-hidden rounded-full bg-slate-200/80"
                    >
                      <div
                        className="h-full rounded-full bg-primary transition-[width] duration-300 ease-out"
                        style={{ width: `${loadProgress}%` }}
                      />
                    </div>

                    <p className="text-xs text-muted">
                      {sessionState === "loading"
                        ? "Bước 1/2: Khởi tạo phiên đăng nhập an toàn với Grafana..."
                        : "Bước 2/2: Đang kết nối Prometheus, Loki & Tempo để dựng biểu đồ..."}
                    </p>

                    {slowLoad && (
                      <div className="rounded-xl border border-amber-200 bg-amber-50 p-3 text-xs text-amber-800 space-y-2">
                        <div className="flex items-start gap-2">
                          <AlertTriangle className="h-4 w-4 shrink-0 mt-0.5 text-amber-600" />
                          <span>
                            Grafana phản hồi chậm hơn bình thường (có thể dịch vụ đang khởi động lại). Bạn có thể thử tải lại khung hoặc mở trực tiếp ở tab mới.
                          </span>
                        </div>
                        <div className="flex flex-wrap items-center gap-2 pt-0.5">
                          <Button
                            variant="outline"
                            size="sm"
                            leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
                            onClick={
                              sessionState === "loading"
                                ? () => void retryGrafanaSession()
                                : handleReloadFrame
                            }
                          >
                            Tải lại khung
                          </Button>
                          {sessionState === "ready" && (
                            <a
                              href={externalUrl}
                              target="_blank"
                              rel="noopener noreferrer"
                              className="inline-flex items-center gap-1 rounded-lg border border-amber-300 bg-white px-2.5 py-1 text-xs font-semibold text-amber-900 hover:bg-amber-100/60 transition-colors"
                            >
                              <ExternalLink className="h-3.5 w-3.5" />
                              Mở tab mới
                            </a>
                          )}
                        </div>
                      </div>
                    )}
                  </div>
                </div>
              </div>
            )}
            {sessionState === "ready" && (
              <iframe
                ref={iframeRef}
                key={`${activeTab.key}-${reloadNonce}`}
                src={embedUrl}
                title={activeTab.label}
                onLoad={handleIframeLoad}
                className="h-full w-full border-0"
                allowFullScreen
              />
            )}
          </div>
        )}
      </div>
    </div>
  );
};
