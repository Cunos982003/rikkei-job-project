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
import { api } from "../client";

export const reportApi = {
    // Lấy báo cáo tuyển dụng
    getRecruitmentReport: async (
        _params: RecruitmentReportParams
    ): Promise<{ data: RecruitmentReport }> => {
        const response = await api.get("/reports/recruitment", { params: _params });
        return response;
    },

    // Xuất báo cáo Excel
    exportRecruitmentReport: async (
        _params: RecruitmentReportParams
    ): Promise<Blob> => {
        const response = await api.get("/reports/recruitment/export", {
            params: _params,
            responseType: "blob",
        });
        return response.data;
    },
};