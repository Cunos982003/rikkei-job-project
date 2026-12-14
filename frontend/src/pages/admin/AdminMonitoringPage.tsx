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
  icon: React.ComponentType<{ className?: string }>;
}

const DEFAULT_TEMPO_PATH =
  "/explore?schemaVersion=1&panes=%7B%22a%22%3A%7B%22datasource%22%3A%22tempo%22%2C%22queries%22%3A%5B%7B%22refId%22%3A%22A%22%2C%22datasource%22%3A%7B%22type%22%3A%22tempo%22%2C%22uid%22%3A%22tempo%22%7D%2C%22queryType%22%3A%22traceqlSearch%22%7D%5D%2C%22range%22%3A%7B%22from%22%3A%22now-1h%22%2C%22to%22%3A%22now%22%7D%7D%7D";

const MONITORING_TABS: MonitoringTab[] = [
  {
    key: "vps-ops",
    label: "VPS Overview",
    path: "/d/rikkei-vps-ops",
    icon: Server,
  },
  {
    key: "app-api",
    label: "Application & API",
    path: "/d/rikkei-app-api",
    icon: Activity,
  },
  {
    key: "dash-01",
    label: "Database & JVM",
    path: "/d/rikkei-system-overview",
    icon: BarChart3,
  },
  {
    key: "dash-04",
    label: "AI & Quota",
    path: "/d/rikkei-ai-quota",
    icon: Sparkles,
  },
  {
    key: "loki",
    label: "Centralized Logs",
    path: "/d/rikkei-loki-logs",
    icon: FileText,
  },
  {
    key: "tempo",
    label: "Tempo Traces",
    path: DEFAULT_TEMPO_PATH,
    icon: GitBranch,
  },
  {
    key: "alerts",
    label: "Alert Rules",
    path: "/alerting/list",
    icon: BellRing,
  },
];

// Same-origin subpath /grafana để đi qua Nginx auth_request + cookie JWT SSO
const GRAFANA_BASE_URL = "/grafana";

export const AdminMonitoringPage: React.FC = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const iframeRef = useRef<HTMLIFrameElement | null>(null);
  const [reloadNonce, setReloadNonce] = useState(0);
  const [tempoSubPath, setTempoSubPath] = useState<string>(DEFAULT_TEMPO_PATH);
  const [sessionState, setSessionState] = useState<"loading" | "ready" | "error">("loading");

  const retryGrafanaSession = useCallback(async () => {
    setSessionState("loading");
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
    setSearchParams({ tab: key });
    setReloadNonce((n) => n + 1);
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
            onClick={() => setReloadNonce((n) => n + 1)}
          >
            Tải lại khung
          </Button>
          <a
            href={externalUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center gap-1.5 rounded-lg border border-primary bg-primary px-3 py-1.5 text-xs font-semibold text-white hover:bg-primary-hover transition-colors"
          >
            <ExternalLink className="h-3.5 w-3.5" />
            Mở tab mới
          </a>
        </div>
      </div>

      {/* Tabs chuyển nhanh giữa các dashboard */}
      <div className="flex flex-wrap items-center gap-2">
        {MONITORING_TABS.map((tab) => {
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
              {tab.label}
            </button>
          );
        })}
      </div>

      {/* Iframe nhúng Grafana */}
      <div className="overflow-hidden rounded-xl border border-border bg-background shadow-xs">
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
          <iframe
            ref={iframeRef}
            key={`${activeTab.key}-${reloadNonce}`}
            src={embedUrl}
            title={activeTab.label}
            className="h-[calc(100vh-15rem)] min-h-[640px] w-full border-0"
            allowFullScreen
          />
        )}
      </div>
    </div>
  );
};
