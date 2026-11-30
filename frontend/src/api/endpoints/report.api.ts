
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
    // Lấy báo cáo tuyển dụng
    getRecruitmentReport: async (
        _params: RecruitmentReportParams
    ): Promise<{ data: RecruitmentReport }> => {
        // TODO: Thay bằng API thật khi Backend sẵn sàng.
        // return client.get("/reports/recruitment", { params: _params });

        // Tạm thời sử dụng Mock Data.
        return new Promise((resolve) => {
            setTimeout(() => {
                resolve({
                    data: {
                        totals: {
                            views: 1250,
                            applications: 320,
                            interviews: 85,
                            offers: 25,
                            hires: 15,
                        },

                        funnel: [
                            { step: "Xem JD", count: 1250, rate: 100 },
                            { step: "Ứng tuyển", count: 320, rate: 25.6 },
                            { step: "Phỏng vấn", count: 85, rate: 26.5 },
                            { step: "Offer", count: 25, rate: 29.4 },
                            { step: "Nhận việc", count: 15, rate: 60 },
                        ],

                        byDay: [
                            {
                                date: "01/11",
                                applications: 20,
                                interviews: 8,
                                offers: 3,
                                hires: 2,
                            },
                            {
                                date: "05/11",
                                applications: 35,
                                interviews: 12,
                                offers: 6,
                                hires: 5,
                            },
                            {
                                date: "10/11",
                                applications: 40,
                                interviews: 15,
                                offers: 5,
                                hires: 3,
                            },
                            {
                                date: "15/11",
                                applications: 25,
                                interviews: 10,
                                offers: 7,
                                hires: 4,
                            },
                            {
                                date: "20/11",
                                applications: 50,
                                interviews: 20,
                                offers: 4,
                                hires: 1,
                            },
                        ],

                        byJob: [
                            {
                                jobId: "1",
                                jobTitle: "Thực tập sinh Java Backend",
                                views: 500,
                                applications: 150,
                                interviews: 40,
                                offers: 10,
                                hires: 8,
                            },
                            {
                                jobId: "2",
                                jobTitle: "Frontend ReactJS",
                                views: 450,
                                applications: 120,
                                interviews: 30,
                                offers: 12,
                                hires: 5,
                            },
                            {
                                jobId: "3",
                                jobTitle: "DevOps Engineer",
                                views: 300,
                                applications: 50,
                                interviews: 15,
                                offers: 3,
                                hires: 2,
                            },
                        ],

                        byCompany: [],
                    },
                });
            }, 500);
        });
    },

    // Xuất báo cáo Excel
    exportRecruitmentReport: async (
        _params: RecruitmentReportParams
    ): Promise<Blob> => {
        // TODO: Thay bằng API thật khi Backend hỗ trợ.
        // return client.get("/reports/recruitment/export", {
        //     params: _params,
        //     responseType: "blob",
        // }).then((res) => res.data);

        // Hiện tại Backend chưa hỗ trợ xuất Excel.
        return Promise.reject(
            new Error("Chức năng xuất Excel đang chờ Backend phát triển.")
        );
    },
};
