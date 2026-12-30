import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { RecruitmentBoardPage } from "../RecruitmentBoardPage";
import { useAuthStore } from "@/store/useAuthStore";
import { api } from "@/api/client";
import { staffCompaniesApi } from "@/api/endpoints/staffCompanies.api";
import { staffJobsApi } from "@/api/endpoints/staffJobs.api";
import type { JobResponse } from "@/api/endpoints/hrJobs.api";
import { jobCandidatesApi } from "@/api/endpoints/jobCandidates.api";
import { boardApi } from "@/api/endpoints/board.api";
import { recruitmentApi } from "@/api/endpoints/recruitment.api";

describe("RecruitmentBoardPage JD & company filter", () => {
  let queryClient: QueryClient;

  beforeEach(() => {
    queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
    queryClient.clear();
  });

  it("loads companies and company jobs (including PRIVATE JDs) for STAFF matching URL job company", async () => {
    useAuthStore.setState({
      isAuthenticated: true,
      accessToken: "staff-jwt",
      user: {
        id: "staff-1",
        email: "staff@rikkei.vn",
        fullName: "Staff One",
        role: "STAFF",
        mustChangePassword: false,
      },
    });

    const jobBaId = "589b0438-1111-2222-3333-444455556f64";
    const jobFeId = "aaaaaaaa-1111-2222-3333-444455556666";

    vi.spyOn(api, "get").mockImplementation(async (url: string) => {
      if (url === `/jobs/${jobBaId}`) {
        return {
          success: true,
          statusCode: 200,
          message: "OK",
          timestamp: "",
          data: {
            id: jobBaId,
            title: "Business Analyst",
            companyId: "comp-2",
            companyName: "Công ty Cổ phần Rikkeisoft",
            status: "APPROVED",
            visibility: "PRIVATE",
          },
        };
      }
      throw new Error(`Unexpected api.get: ${url}`);
    });

    vi.spyOn(staffCompaniesApi, "list").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        items: [
          {
            id: "comp-1",
            name: "Công ty Alpha",
            taxCode: "0101",
            industry: null,
            size: null,
            address: null,
            city: null,
            logoUrl: null,
            status: "ACTIVE",
            totalHr: 1,
            totalJd: 1,
          },
          {
            id: "comp-2",
            name: "Công ty Cổ phần Rikkeisoft",
            taxCode: "0202",
            industry: null,
            size: null,
            address: null,
            city: null,
            logoUrl: null,
            status: "ACTIVE",
            totalHr: 2,
            totalJd: 1,
          },
        ],
        pagination: {
          page: 0,
          size: 100,
          totalElements: 2,
          totalPages: 1,
          isFirst: true,
          isLast: true,
          hasNext: false,
          hasPrevious: false,
        },
      },
    });

    const staffJobsSpy = vi.spyOn(staffJobsApi, "getStaffJobs").mockImplementation(async (params) => {
      const items: JobResponse[] =
        params?.companyId === "comp-2"
          ? [
              {
                id: jobBaId,
                companyId: "comp-2",
                companyName: "Công ty Cổ phần Rikkeisoft",
                title: "Business Analyst",
                position: "Business Analyst",
                level: "INTERN",
                type: "INTERNSHIP",
                quantity: 5,
                workMode: "ONSITE",
                deadline: "2027-01-16",
                status: "APPROVED",
                visibility: "PRIVATE",
                skills: [],
                createdAt: "",
                updatedAt: "",
              },
            ]
          : [
              {
                id: jobFeId,
                companyId: "comp-1",
                companyName: "Công ty Alpha",
                title: "Frontend React",
                position: "Frontend React",
                level: "JUNIOR",
                type: "FULLTIME",
                quantity: 2,
                workMode: "ONSITE",
                deadline: "2027-01-16",
                status: "CLOSED",
                visibility: "PUBLIC",
                skills: [],
                createdAt: "",
                updatedAt: "",
              },
            ];
      return {
        success: true,
        statusCode: 200,
        message: "OK",
        timestamp: "",
        data: {
          items,
          pagination: {
            page: 0,
            size: 100,
            totalElements: items.length,
            totalPages: 1,
            isFirst: true,
            isLast: true,
            hasNext: false,
            hasPrevious: false,
          },
        },
      };
    });

    vi.spyOn(boardApi, "getBoard").mockImplementation(async (jobId: string) => ({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        jobId,
        jobTitle: jobId === jobBaId ? "Business Analyst" : "Frontend React",
        columns: [
          { status: "SUBMITTED", count: 0, items: [] },
          { status: "SCREENING", count: 0, items: [] },
          { status: "INTERVIEW", count: 0, items: [] },
          { status: "OFFER", count: 0, items: [] },
          { status: "HIRED", count: 0, items: [] },
          { status: "REJECTED", count: 0, items: [] },
          { status: "WITHDRAWN", count: 0, items: [] },
        ],
      },
    }));

    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={[`/staff/jobs/${jobBaId}/board`]}>
          <Routes>
            <Route path="/staff/jobs/:id/board" element={<RecruitmentBoardPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => expect(staffJobsSpy).toHaveBeenCalledWith({ companyId: "comp-2", page: 0, size: 100 }));
    const companyTrigger = await screen.findByRole("button", { name: "Công ty Cổ phần Rikkeisoft" });
    expect(companyTrigger).toBeInTheDocument();

    // Mở dropdown chọn JD của Rikkeisoft -> thấy JD nội bộ Business Analyst, sau đó đóng lại
    const jdTrigger = await screen.findByRole("button", { name: "Business Analyst" });
    fireEvent.click(jdTrigger);
    expect(await screen.findByText("Business Analyst (Nội bộ • Đang mở)")).toBeInTheDocument();
    fireEvent.click(jdTrigger);

    // Mở dropdown chọn công ty và chuyển sang Công ty Alpha
    fireEvent.click(companyTrigger);
    fireEvent.click(await screen.findByText("Công ty Alpha"));
    await waitFor(() => expect(staffJobsSpy).toHaveBeenCalledWith({ companyId: "comp-1", page: 0, size: 100 }));

    fireEvent.click(await screen.findByRole("button", { name: "Frontend React" }));
    expect(await screen.findByText("Frontend React (Đã đóng)")).toBeInTheDocument();
  });

  it("formats HR job filter labels with Vietnamese status", async () => {
    useAuthStore.setState({
      isAuthenticated: true,
      accessToken: "hr-jwt",
      user: {
        id: "hr-1",
        email: "hr@rikkei.vn",
        fullName: "HR One",
        role: "HR",
        mustChangePassword: false,
      },
    });

    const jobHrId = "bbbbbbbb-1111-2222-3333-444455556666";
    vi.spyOn(jobCandidatesApi, "getJobSummaries").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: [
        {
          id: jobHrId,
          title: "Backend Java",
          status: "APPROVED",
          shortlistCount: 0,
          invitationCount: 0,
        },
      ],
    });

    vi.spyOn(boardApi, "getBoard").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        jobId: jobHrId,
        jobTitle: "Backend Java",
        columns: [
          { status: "SUBMITTED", count: 0, items: [] },
          { status: "SCREENING", count: 0, items: [] },
          { status: "INTERVIEW", count: 0, items: [] },
          { status: "OFFER", count: 0, items: [] },
          { status: "HIRED", count: 0, items: [] },
          { status: "REJECTED", count: 0, items: [] },
          { status: "WITHDRAWN", count: 0, items: [] },
        ],
      },
    });

    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={[`/hr/jobs/${jobHrId}/board`]}>
          <Routes>
            <Route path="/hr/jobs/:id/board" element={<RecruitmentBoardPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    const jdTrigger = await screen.findByRole("button", { name: "Backend Java" });
    fireEvent.click(jdTrigger);
    expect(await screen.findByText("Backend Java (Đang mở)")).toBeInTheDocument();
  });

  it("defaults interviewerEmail to current HR email and renders synced Offer modal when APPROVED; locks Kanban when CLOSED", async () => {
    useAuthStore.setState({
      isAuthenticated: true,
      accessToken: "hr-jwt",
      user: {
        id: "hr-1",
        email: "hr.owner@rikkei.vn",
        fullName: "HR Owner",
        role: "HR",
        mustChangePassword: false,
      },
    });

    const jobOpenId = "cccccccc-1111-2222-3333-444455556666";
    const jobClosedId = "dddddddd-1111-2222-3333-444455556666";
    vi.spyOn(jobCandidatesApi, "getJobSummaries").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: [
        {
          id: jobOpenId,
          title: "Backend Java",
          status: "APPROVED",
          shortlistCount: 0,
          invitationCount: 0,
        },
        {
          id: jobClosedId,
          title: "Closed Frontend",
          status: "CLOSED",
          shortlistCount: 0,
          invitationCount: 0,
        },
      ],
    });

    vi.spyOn(recruitmentApi, "getReviewDetails").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        recruitment: {
          id: "app-1",
          jobId: jobOpenId,
          cvId: "cv-1",
          cvSnapshotUrl: null,
          coverLetter: null,
          status: "INTERVIEW",
          createdAt: "2026-12-23T03:00:00Z",
          updatedAt: "2026-12-23T03:00:00Z",
        },
        candidateId: "cand-1",
        candidateEmail: "cand1@test.vn",
        coverLetter: null,
        cvSnapshotUrl: null,
        score: 80,
        rounds: [],
        history: [],
        offer: null,
        employmentRecord: null,
      },
    });

    vi.spyOn(boardApi, "getBoard").mockImplementation(async (jobId: string) => ({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        jobId,
        jobTitle: jobId === jobClosedId ? "Closed Frontend" : "Backend Java",
        jobStatus: jobId === jobClosedId ? "CLOSED" : "APPROVED",
        columns: [
          { status: "SUBMITTED", count: 0, items: [] },
          { status: "SCREENING", count: 0, items: [] },
          {
            status: "INTERVIEW",
            count: 1,
            items: [
              {
                applicationId: "app-1",
                candidateName: "Nguyễn Văn A",
                candidateEmail: "cand1@test.vn",
                matchScore: 88,
                appliedAt: "2026-12-23T03:00:00Z",
                nextInterviewAt: null,
                candidateId: "cand-1",
                cvId: "cv-1",
              },
            ],
          },
          { status: "OFFER", count: 0, items: [] },
          { status: "HIRED", count: 0, items: [] },
          { status: "REJECTED", count: 0, items: [] },
          { status: "WITHDRAWN", count: 0, items: [] },
        ],
      },
    }));

    const { unmount } = render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={[`/hr/jobs/${jobOpenId}/board`]}>
          <Routes>
            <Route path="/hr/jobs/:id/board" element={<RecruitmentBoardPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    const card = await screen.findByText("Nguyễn Văn A");
    fireEvent.click(card);

    const scheduleBtn = await screen.findByRole("button", { name: "Đặt lịch" });
    fireEvent.click(scheduleBtn);
    const interviewerInput = await screen.findByPlaceholderText("interviewer@company.com");
    expect(interviewerInput).toHaveValue("hr.owner@rikkei.vn");
    fireEvent.click(screen.getByRole("button", { name: "Hủy" }));

    fireEvent.click(await screen.findByRole("button", { name: "Gửi Offer" }));
    expect(await screen.findByText(/Thư mời nhận việc \(Offer\) & Xác nhận đi làm/i)).toBeInTheDocument();
    const posInput = screen.getByPlaceholderText("Ví dụ: Java Backend Developer (Junior)");
    fireEvent.change(posInput, { target: { value: "Senior Draft Title" } });
    expect(posInput).toHaveValue("Senior Draft Title");
    expect(screen.getByRole("button", { name: /Gửi thư mời nhận việc \(Offer\)/i })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Hủy" }));

    // Reopening Offer modal for the same candidate must start with a clean form
    fireEvent.click(await screen.findByRole("button", { name: "Gửi Offer" }));
    expect(await screen.findByPlaceholderText("Ví dụ: Java Backend Developer (Junior)")).toHaveValue("");
    fireEvent.click(screen.getByRole("button", { name: "Hủy" }));

    unmount();

    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={[`/hr/jobs/${jobClosedId}/board`]}>
          <Routes>
            <Route path="/hr/jobs/:id/board" element={<RecruitmentBoardPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    expect(await screen.findByText(/Tin tuyển dụng đã đóng — bạn chỉ có thể xem thông tin/i)).toBeInTheDocument();
    const closedCard = await screen.findByText("Nguyễn Văn A");
    fireEvent.click(closedCard);
    expect(screen.queryByRole("button", { name: "Đặt lịch" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Gửi Offer" })).not.toBeInTheDocument();
  });
});
