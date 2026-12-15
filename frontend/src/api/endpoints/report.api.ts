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
    companyId?: string;
    companyName?: string;
    views: number;
    applications: number;
    interviews: number;
    offers: number;
    hires: number;
}

export interface CompanyStat {
    companyId: string;
    companyName: string;
    views: number;
    applications: number;
    interviews: number;
    offers: number;
    hires: number;
}

export interface DailyStat {
    date: string;
    views: number;
    applications: number;
    interviews: number;
    offers: number;
    hires: number;
}

export interface FilterOption {
    id: string;
    label: string;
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
    byCompany: CompanyStat[];
    byDay: DailyStat[];
    availableCompanies?: FilterOption[];
    availableJobs?: FilterOption[];
    availableCourses?: string[];
    warnings?: string[];
}

// API functions
import { api, axiosInstance } from "../client";
import type { ApiResponse } from "../types/api";

export const reportApi = {
    // Lấy báo cáo tuyển dụng
    getRecruitmentReport: async (
        params: RecruitmentReportParams
    ): Promise<ApiResponse<RecruitmentReport>> => {
        const cleanParams = Object.fromEntries(
            Object.entries(params).filter(([, value]) => value !== undefined && value !== "")
        );
        return api.get<RecruitmentReport>("/reports/recruitment", { params: cleanParams });
    },

    // Xuất báo cáo Excel - dùng axiosInstance trực tiếp để giữ nguyên Blob
    exportRecruitmentReport: async (
        params: RecruitmentReportParams
    ): Promise<Blob> => {
        const cleanParams = Object.fromEntries(
            Object.entries(params).filter(([, value]) => value !== undefined && value !== "")
        );
        const response = await axiosInstance.get("/reports/recruitment/export", {
            params: cleanParams,
            responseType: "blob",
        });
        return response.data;
    },
};
