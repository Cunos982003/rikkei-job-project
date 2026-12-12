// frontend/src/api/endpoints/report.api.ts
import { api } from "../client";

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
    // Gọi API lấy dữ liệu thật từ Backend
    getRecruitmentReport: async (
        params: RecruitmentReportParams
    ): Promise<{ data: RecruitmentReport }> => {
        const response = await api.get<RecruitmentReport>("/reports/recruitment", { params });
        return { data: response.data };
    },

    // Gọi API xuất file Excel thật
    exportRecruitmentReport: async (
        params: RecruitmentReportParams
    ): Promise<Blob> => {
        const response = await api.get<Blob>("/reports/recruitment/export", {
            params,
            responseType: "blob",
        });
        return response.data as unknown as Blob;
    },
};