import React, { useCallback, useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import {
  Activity,
  BarChart3,
  Sparkles,
  Server,
  FileText,
  GitBranch,
  BellRing,
  ExternalLink,
  RefreshCw,
} from "lucide-react";
import { Button } from "../../components/common/Button";
import apiClient from "../../api/client";

type MonitoringTabKey = "vps-ops" | "app-api" | "dash-01" | "dash-04" | "loki" | "tempo" | "alerts";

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
    key: "tempo",
    label: "Tempo Traces",
    path: DEFAULT_TEMPO_PATH,
    group: "investigate",
    icon: GitBranch,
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

export const AdminMonitoringPage: React.FC = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const iframeRef = useRef<HTMLIFrameElement | null>(null);
  const [reloadNonce, setReloadNonce] = useState(0);
  const [tempoSubPath, setTempoSubPath] = useState<string>(DEFAULT_TEMPO_PATH);
  const [hasTempoTrace, setHasTempoTrace] = useState(false);
  const [iframeLoading, setIframeLoading] = useState(true);
  const [firingAlertCount, setFiringAlertCount] = useState(0);
  const [sessionState, setSessionState] = useState<"loading" | "ready" | "error">("loading");

  const retryGrafanaSession = useCallback(async () => {
    setSessionState("loading");
    setIframeLoading(true);
    try {
      await apiClient.post("/monitoring/session");
      setSessionState("ready");
    } catch {
      setSessionState("error");
    }
  }, []);

  useEffect(() => {
    let active = true;
    apiClient
      .post("/monitoring/session")
      .then(() => {
        if (active) setSessionState("ready");
      })
      .catch(() => {
        if (active) setSessionState("error");
      });
    return () => {
      active = false;
    };
  }, []);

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

  const activeSubPath = activeTab.key === "tempo" ? tempoSubPath : activeTab.path;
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
          if (activeTab.key !== "tempo" || !hasKiosk) {
            const subPath = pathname.slice(GRAFANA_BASE_URL.length) + search;
            const cleaned = subPath.replace(/([?&])kiosk(=[^&]*)?(&|$)/, (_, prefix, _val, suffix) =>
              suffix === "&" ? prefix : "",
            );
            setTempoSubPath(cleaned || DEFAULT_TEMPO_PATH);
            setHasTempoTrace(true);
            setIframeLoading(true);
            setSearchParams({ tab: "tempo" });
            setReloadNonce((n) => n + 1);
          }
        }
      } catch {
        // Bỏ qua nếu iframe chưa sẵn sàng
      }
    }, 250);
    return () => window.clearInterval(timer);
  }, [activeTab.key, sessionState, setSearchParams]);

  const handleSelectTab = (key: MonitoringTabKey) => {
    setIframeLoading(true);
    setSearchParams({ tab: key });
    setReloadNonce((n) => n + 1);
  };

  const handleReloadFrame = () => {
    setIframeLoading(true);
    setReloadNonce((n) => n + 1);
  };

  const visibleTabs = MONITORING_TABS.filter(
    (tab) => tab.key !== "tempo" || hasTempoTrace || activeTab.key === "tempo",
  );
  const dashboardTabs = visibleTabs.filter((t) => t.group === "dashboard");
  const investigateTabs = visibleTabs.filter((t) => t.group === "investigate");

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
        {sessionState === "loading" && (
          <div className="flex h-[calc(100vh-15rem)] min-h-[640px] items-center justify-center text-sm text-muted">
            Đang xác thực phiên Grafana SSO...
          </div>
        )}
        {sessionState === "error" && (
          <div className="flex h-[calc(100vh-15rem)] min-h-[640px] flex-col items-center justify-center gap-3 text-sm text-muted">
            <p>Không thể khởi tạo phiên đăng nhập Grafana tự động.</p>
            <Button variant="outline" size="sm" onClick={() => void retryGrafanaSession()}>
              Thử lại
            </Button>
          </div>
        )}
        {sessionState === "ready" && (
          <>
            {iframeLoading && (
              <div className="pointer-events-none absolute inset-0 z-10 flex items-center justify-center bg-background/70 backdrop-blur-[1px] text-sm text-muted">
                Đang tải {activeTab.label}...
              </div>
            )}
            <iframe
              ref={iframeRef}
              key={`${activeTab.key}-${reloadNonce}`}
              src={embedUrl}
              title={activeTab.label}
              onLoad={() => setIframeLoading(false)}
              className="h-[calc(100vh-15rem)] min-h-[640px] w-full border-0"
              allowFullScreen
            />
          </>
        )}
      </div>
    </div>
  );
};
