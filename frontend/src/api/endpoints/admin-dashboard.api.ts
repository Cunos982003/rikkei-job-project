import { api } from "../client";

export interface UsersBlock {
  degraded: boolean;
  errorMessage: string | null;
  total: number;
  active: number;
  locked: number;
  byRole: Record<string, number>;
  byStatus: Record<string, number>;
}

export interface CompaniesBlock {
  degraded: boolean;
  errorMessage: string | null;
  total: number;
  active: number;
  locked: number;
}

export interface JobsBlock {
  degraded: boolean;
  errorMessage: string | null;
  total: number;
  draft: number;
  pending: number;
  approved: number;
  rejected: number;
  closed: number;
  expired: number;
}

export interface RecruitmentBlock {
  degraded: boolean;
  errorMessage: string | null;
  applicationsTotal: number;
  applicationsByStatus: Record<string, number>;
  interviewsTotal: number;
  interviewsScheduled: number;
  interviewsDone: number;
  interviewsCancelled: number;
  offersTotal: number;
  offersSent: number;
  offersAccepted: number;
  offersDeclined: number;
  offersExpired: number;
  hiredTotal: number;
}

export interface AiHealthBlock {
  degraded: boolean;
  errorMessage: string | null;
  activeProvider: string;
  aiEnabled: boolean;
  totalRequests: number;
  okCount: number;
  errorCount: number;
  blockedCount: number;
  fallbackCount: number;
  fallbackRatePercent: number;
}

export interface AdminDashboardSummary {
  users: UsersBlock;
  companies: CompaniesBlock;
  jobs: JobsBlock;
  recruitment: RecruitmentBlock;
  ai: AiHealthBlock;
  degraded: boolean;
  cached: boolean;
  generatedAt: string;
  cacheTtlSeconds: number;
}

export type DashboardTrendsRange = "week" | "month";

export interface TrendBucket {
  key: string;
  label: string;
  applications: number;
  interviews: number;
  offers: number;
  hired: number;
  conversionRate: number;
}

export interface AdminDashboardTrends {
  range: DashboardTrendsRange;
  fromDate: string;
  toDate: string;
  totalApplications: number;
  interviewStageCount: number;
  offerStageCount: number;
  hiredCount: number;
  interviewConversionRate: number;
  offerConversionRate: number;
  hireConversionRate: number;
  points: TrendBucket[];
  degraded: boolean;
  errorMessage: string | null;
  cached: boolean;
  generatedAt: string;
  cacheTtlSeconds: number;
}

export interface DashboardAlertItem {
  id: string;
  type: string;
  severity: "HIGH" | "MEDIUM" | "LOW";
  title: string;
  description: string;
  count: number;
  metricValue: number;
  threshold: number;
  actionUrl: string;
  actionLabel: string;
  sourceService: string;
}

export interface SourceHealth {
  degraded: boolean;
  errorMessage: string | null;
}

export interface AlertThresholdsSnapshot {
  stalePendingJobsHours: number;
  staleApplicationsHours: number;
  aiWindowHours: number;
  aiFallbackRateThresholdPercent: number;
  aiMinSamples: number;
  lockedAccountsThreshold: number;
}

export interface AdminDashboardAlerts {
  items: DashboardAlertItem[];
  thresholds: AlertThresholdsSnapshot;
  sources: Record<string, SourceHealth>;
  degraded: boolean;
  cached: boolean;
  generatedAt: string;
  cacheTtlSeconds: number;
}

export const adminDashboardApi = {
  getSummary: async (): Promise<AdminDashboardSummary> => {
    const res = await api.get<AdminDashboardSummary>("/admin/dashboard/summary", {
      silentError: true,
    });
    return res.data as AdminDashboardSummary;
  },

  getTrends: async (range: DashboardTrendsRange): Promise<AdminDashboardTrends> => {
    const res = await api.get<AdminDashboardTrends>("/admin/dashboard/trends", {
      params: { range },
      silentError: true,
    });
    return res.data as AdminDashboardTrends;
  },

  getAlerts: async (): Promise<AdminDashboardAlerts> => {
    const res = await api.get<AdminDashboardAlerts>("/admin/dashboard/alerts", {
      silentError: true,
    });
    return res.data as AdminDashboardAlerts;
  },
};
