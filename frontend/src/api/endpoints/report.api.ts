// Re-export from feature module for backward compatibility
// Types
export interface RecruitmentReportParams {
    from?: string;
    to?: string;
    companyId?: string;
    jobId?: string;
    courseName?: string;
}

export interface FunnelStep {
    step: string;
    count: number;
    rate: number;
}

export interface JobStat {
    jobId: string;
    jobTitle: string;
    views: number;
    applications: number;
    interviews: number;
    offers: number;
    hires: number;
}

export interface DailyStat {
    date: string;
    applications: number;
    interviews: number;
    offers: number;
    hires: number;
}

export interface RecruitmentReport {
    totals: {
        views: number;
        applications: number;
        interviews: number;
        offers: number;
        hires: number;
    };
    funnel: FunnelStep[];
    byJob: JobStat[];
    byCompany: any[];
    byDay: DailyStat[];
}

// API functions
import { api, axiosInstance } from "../client";
import type { ApiResponse } from "../types/api";

export const reportApi = {
    // Lấy báo cáo tuyển dụng
    getRecruitmentReport: async (
        _params: RecruitmentReportParams
    ): Promise<ApiResponse<RecruitmentReport>> => {
        const response = await api.get<RecruitmentReport>("/reports/recruitment", { params: _params });
        return response;
    },

    // Xuất báo cáo Excel - use axiosInstance directly to avoid response interceptor wrapping blob
    exportRecruitmentReport: async (
        _params: RecruitmentReportParams
    ): Promise<Blob> => {
        const response = await axiosInstance.get("/reports/recruitment/export", {
            params: _params,
            responseType: "blob",
        });
        return response.data;
    },
};