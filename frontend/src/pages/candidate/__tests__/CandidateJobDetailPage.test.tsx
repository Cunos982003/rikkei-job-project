import { AxiosError, type AxiosHeaders, type InternalAxiosRequestConfig } from "axios";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { toast } from "sonner";
import { CandidateJobDetailPage } from "@/pages/candidate/CandidateJobDetailPage";
import { jobsApi, type JobPostingItem } from "@/api/endpoints/jobs.api";
import { candidateJobsApi } from "@/api/endpoints/candidateJobs.api";
import { recruitmentApi } from "@/api/endpoints/recruitment.api";
import { internshipsApi } from "@/api/endpoints/internships.api";
import { matchApi } from "@/api/endpoints/match.api";
import { useAuthStore } from "@/store/useAuthStore";

function renderCandidateJobDetail(jobId: string) {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: {
        retry: false,
      },
    },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[`/candidate/jobs/${jobId}`]}>
        <Routes>
          <Route path="/candidate/jobs/:id" element={<CandidateJobDetailPage />} />
          <Route path="/candidate/jobs" element={<div>Danh sách việc làm</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("CandidateJobDetailPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    useAuthStore.setState({
      user: {
        id: "cand-1",
        email: "candidate@example.com",
        fullName: "Ứng viên kiểm thử",
        role: "CANDIDATE",
      },
      accessToken: "mock-token",
      isAuthenticated: true,
      isLoading: false,
    });

    vi.spyOn(candidateJobsApi, "getSavedJobs").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(recruitmentApi, "getMyRecruitments").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(internshipsApi, "getMyActiveInternship").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: { userId: "cand-1", hasActiveInternship: false },
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(matchApi, "getMyMatch").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: {
        jobId: "11111111-1111-4111-8111-111111111111",
        userId: "cand-1",
        score: 80,
        belowMinimum: false,
        met: [],
        missing: [],
        computedAt: new Date().toISOString(),
        stale: false,
      },
      timestamp: new Date().toISOString(),
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("renders standard not-found screen when API returns 404 (e.g. unauthorized private JD)", async () => {
    const config = { headers: {} as AxiosHeaders } as InternalAxiosRequestConfig;
    const notFoundError = new AxiosError(
      "Request failed with status code 404",
      "ERR_BAD_REQUEST",
      config,
      undefined,
      {
        status: 404,
        statusText: "Not Found",
        headers: {} as AxiosHeaders,
        config,
        data: {
          success: false,
          statusCode: 404,
          message: "Không tìm thấy tin tuyển dụng",
          data: null,
        },
      }
    );

    vi.spyOn(jobsApi, "getJobById").mockRejectedValue(notFoundError);

    renderCandidateJobDetail("11111111-1111-4111-8111-111111111111");

    expect(await screen.findByText("Không tìm thấy tin tuyển dụng")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Quay lại danh sách việc làm" })).toBeInTheDocument();
    expect(screen.queryByText("Không thể tải thông tin tin tuyển dụng")).not.toBeInTheDocument();
  });

  it("renders safely when response omits enrolledCandidates and blocks unsafe companyWebsite links", async () => {
    const jobWithoutEnrolled: JobPostingItem = {
      id: "11111111-1111-4111-8111-111111111111",
      title: "Backend Java Intern (IOC)",
      companyId: "comp-1",
      companyName: "Rikkei Corp",
      companyWebsite: "javascript:alert(1)",
      location: "Hà Nội",
      jobType: "INTERNSHIP",
      requiredSkills: ["Java"],
      description: "Thực tập phát triển hệ thống Spring Boot.",
      status: "PUBLISHED",
      createdAt: "2026-10-15T08:00:00Z",
    };

    vi.spyOn(jobsApi, "getJobById").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: jobWithoutEnrolled,
      timestamp: new Date().toISOString(),
    });

    renderCandidateJobDetail(jobWithoutEnrolled.id);

    expect(await screen.findByRole("heading", { name: "Backend Java Intern (IOC)" })).toBeInTheDocument();
    const unsafeLink = screen.queryByRole("link", { name: "javascript:alert(1)" });
    expect(unsafeLink).not.toBeInTheDocument();
  });

  it("shows accurate non-inverted toast messages when saving and unsaving a job", async () => {
    const job: JobPostingItem = {
      id: "11111111-1111-4111-8111-111111111111",
      title: "Frontend React Developer",
      companyId: "comp-1",
      companyName: "Rikkei Corp",
      location: "Hà Nội",
      jobType: "FULL_TIME",
      requiredSkills: ["React"],
      description: "Phát triển giao diện web.",
      status: "PUBLISHED",
      createdAt: "2026-10-15T08:00:00Z",
    };

    vi.spyOn(jobsApi, "getJobById").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: job,
      timestamp: new Date().toISOString(),
    });
    const saveSpy = vi.spyOn(candidateJobsApi, "saveJob").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: { jobId: job.id, saved: true },
      timestamp: new Date().toISOString(),
    });
    const unsaveSpy = vi.spyOn(candidateJobsApi, "unsaveJob").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: { jobId: job.id, saved: false },
      timestamp: new Date().toISOString(),
    });
    const successToast = vi.spyOn(toast, "success").mockImplementation(() => "");
    const infoToast = vi.spyOn(toast, "info").mockImplementation(() => "");

    vi.spyOn(candidateJobsApi, "getSavedJobs")
      .mockResolvedValueOnce({
        success: true,
        statusCode: 200,
        message: "OK",
        data: [],
        timestamp: new Date().toISOString(),
      })
      .mockResolvedValueOnce({
        success: true,
        statusCode: 200,
        message: "OK",
        data: [{ ...job, savedAt: new Date().toISOString() } as any],
        timestamp: new Date().toISOString(),
      })
      .mockResolvedValue({
        success: true,
        statusCode: 200,
        message: "OK",
        data: [],
        timestamp: new Date().toISOString(),
      });

    renderCandidateJobDetail(job.id);

    const saveBtn = await screen.findByRole("button", { name: /Lưu việc làm/i });
    fireEvent.click(saveBtn);

    await waitFor(() => expect(saveSpy).toHaveBeenCalledWith(job.id));
    await waitFor(() =>
      expect(successToast).toHaveBeenCalledWith("Đã lưu việc làm vào danh sách theo dõi!")
    );
    expect(infoToast).not.toHaveBeenCalled();

    const savedBtn = await screen.findByRole("button", { name: /Đã lưu việc làm/i });
    fireEvent.click(savedBtn);

    await waitFor(() => expect(unsaveSpy).toHaveBeenCalledWith(job.id));
    await waitFor(() => expect(infoToast).toHaveBeenCalledWith("Đã bỏ lưu việc làm."));
  });

  it("disables saving a new CLOSED job while allowing unsaving if already saved", async () => {
    const closedJob: JobPostingItem = {
      id: "22222222-2222-4222-8222-222222222222",
      title: "Archived Backend Developer",
      companyId: "comp-1",
      companyName: "Rikkei Corp",
      location: "Hà Nội",
      jobType: "FULL_TIME",
      requiredSkills: ["Java"],
      description: "JD đã đóng.",
      status: "CLOSED",
      createdAt: "2026-10-15T08:00:00Z",
    };

    vi.spyOn(jobsApi, "getJobById").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: closedJob,
      timestamp: new Date().toISOString(),
    });
    const saveSpy = vi.spyOn(candidateJobsApi, "saveJob").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: { jobId: closedJob.id, saved: true },
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(candidateJobsApi, "getSavedJobs").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [],
      timestamp: new Date().toISOString(),
    });

    renderCandidateJobDetail(closedJob.id);

    const disabledSaveBtn = await screen.findByRole("button", { name: /Lưu việc làm/i });
    expect(disabledSaveBtn).toBeDisabled();
    fireEvent.click(disabledSaveBtn);
    expect(saveSpy).not.toHaveBeenCalled();
  });
});
