import { api } from "../client";
import type { ApiResponse } from "../types/api";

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

export const reportApi = {
    getRecruitmentReport: (params: RecruitmentReportParams): Promise<ApiResponse<RecruitmentReport>> => {
        return api.get("/reports/recruitment", { params });
    },
    exportRecruitmentReport: (params: RecruitmentReportParams): Promise<Blob> => {
        return api.get<Blob>("/reports/recruitment/export", { // <-- Thêm <Blob> ở đây
            params,
            responseType: "blob",
        }).then(res => res.data);
    }
};