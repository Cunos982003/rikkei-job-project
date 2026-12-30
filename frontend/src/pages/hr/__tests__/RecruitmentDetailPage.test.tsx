import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { RecruitmentDetailPage } from "../RecruitmentDetailPage";
import { recruitmentApi, type RecruitmentReviewDetails } from "@/api/endpoints/recruitment.api";
import { hrJobsApi } from "@/api/endpoints/hrJobs.api";
import { useAuthStore } from "@/store/useAuthStore";

vi.mock("@/features/profile/components/InternshipBlock", () => ({
  InternshipBlock: () => <div data-testid="internship-block" />,
}));

vi.mock("@/components/match/MatchScorePanel", () => ({
  MatchScorePanel: () => <div data-testid="match-score-panel" />,
}));

const BASE_DETAIL: RecruitmentReviewDetails = {
  recruitment: {
    id: "f96a6856-1111-2222-3333-444455556666",
    jobId: "job-1",
    cvId: "cv-1",
    cvSnapshotUrl: "/recruitments/f96a6856-1111-2222-3333-444455556666/cv-snapshot",
    coverLetter: "IT-05 automated application",
    status: "SCREENING",
    createdAt: "2026-12-23T03:04:02Z",
    updatedAt: "2026-12-23T03:04:02Z",
  },
  candidateId: "cand-1",
  candidateEmail: "candidate2@rikkeijobs.test",
  coverLetter: "IT-05 automated application",
  cvSnapshotUrl: "/recruitments/f96a6856-1111-2222-3333-444455556666/cv-snapshot",
  score: 0,
  rounds: [],
  history: [],
  offer: null,
  employmentRecord: null,
};

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={["/hr/applications/f96a6856-1111-2222-3333-444455556666"]}>
        <Routes>
          <Route path="/hr/applications/:id" element={<RecruitmentDetailPage />} />
          <Route path="/hr/jobs/:id" element={<div data-testid="hr-job-detail-route">Job Detail Route</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("RecruitmentDetailPage inline CV display", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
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
    Object.defineProperty(URL, "createObjectURL", {
      writable: true,
      value: vi.fn(() => "blob:cv-preview-1"),
    });
    Object.defineProperty(URL, "revokeObjectURL", {
      writable: true,
      value: vi.fn(),
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("renders inline CV iframe and opens CV in new tab via 'Mở CV trong tab mới'", async () => {
    vi.spyOn(recruitmentApi, "getReviewDetails").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: BASE_DETAIL,
    });
    vi.spyOn(recruitmentApi, "getCvSnapshotBlob").mockResolvedValue(
      new Blob(["%PDF-1.4"], { type: "application/pdf" })
    );
    const openSpy = vi.spyOn(window, "open").mockReturnValue({} as Window);

    const { unmount } = renderPage();

    const iframe = await screen.findByTitle("Hiển thị trực tiếp CV ứng viên");
    expect(iframe).toHaveAttribute("src", "blob:cv-preview-1#view=Fit");
    expect(screen.queryByText(/Xem snapshot CV \(PDF\)/i)).not.toBeInTheDocument();

    const openBtn = screen.getByRole("button", { name: /Mở CV trong tab mới/i });
    fireEvent.click(openBtn);
    expect(openSpy).toHaveBeenCalledWith("blob:cv-preview-1", "_blank", "noopener,noreferrer");

    unmount();
    expect(URL.revokeObjectURL).toHaveBeenCalledWith("blob:cv-preview-1");
  });

  it("renders no-CV state when cvSnapshotUrl is null", async () => {
    vi.spyOn(recruitmentApi, "getReviewDetails").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: {
        ...BASE_DETAIL,
        cvSnapshotUrl: null,
        recruitment: { ...BASE_DETAIL.recruitment, cvSnapshotUrl: null },
      },
    });
    const blobSpy = vi.spyOn(recruitmentApi, "getCvSnapshotBlob");

    renderPage();

    expect(await screen.findByText("Không có CV đính kèm")).toBeInTheDocument();
    expect(screen.queryByTitle("Hiển thị trực tiếp CV ứng viên")).not.toBeInTheDocument();
    expect(blobSpy).not.toHaveBeenCalled();
  });

  it("shows fallback error with retry when CV blob load fails", async () => {
    vi.spyOn(recruitmentApi, "getReviewDetails").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: BASE_DETAIL,
    });
    vi.spyOn(recruitmentApi, "getCvSnapshotBlob").mockRejectedValue(new Error("500"));

    renderPage();

    await waitFor(
      () => {
        expect(screen.getByText("Không thể hiển thị trực tiếp CV trên trang")).toBeInTheDocument();
      },
      { timeout: 5000 }
    );
    expect(screen.getByRole("button", { name: /Thử lại/i })).toBeInTheDocument();
  });

  it("displays applied job title, position, and company name", async () => {
    vi.spyOn(recruitmentApi, "getReviewDetails").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: BASE_DETAIL,
    });
    vi.spyOn(hrJobsApi, "getJob").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: {
        id: "job-1",
        companyId: "comp-1",
        companyName: "RikkeiSoft",
        title: "AI & Data Engineer",
        position: "Data Engineer",
        level: "JUNIOR",
        type: "FULLTIME",
        quantity: 2,
        workMode: "ONSITE",
        deadline: "2027-01-31",
        status: "APPROVED",
        skills: [],
        updatedAt: "2026-12-23T09:00:00Z",
      },
    });

    renderPage();

    expect(await screen.findByText("AI & Data Engineer")).toBeInTheDocument();
    expect(screen.getByText("(Data Engineer)")).toBeInTheDocument();
    expect(screen.getByText("RikkeiSoft")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Xem tin tuyển dụng/i }));
    expect(await screen.findByTestId("hr-job-detail-route")).toBeInTheDocument();
  });

  it("locks recruitment mutations when JD is CLOSED while keeping read-only CV viewing", async () => {
    vi.spyOn(recruitmentApi, "getReviewDetails").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: {
        ...BASE_DETAIL,
        jobStatus: "CLOSED",
        recruitment: {
          ...BASE_DETAIL.recruitment,
          status: "INTERVIEW",
          jobStatus: "CLOSED",
        },
      },
    });
    vi.spyOn(hrJobsApi, "getJob").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: {
        id: "job-1",
        companyId: "comp-1",
        companyName: "RikkeiSoft",
        title: "AI & Data Engineer",
        position: "Data Engineer",
        level: "JUNIOR",
        type: "FULLTIME",
        quantity: 2,
        workMode: "ONSITE",
        deadline: "2027-01-31",
        status: "CLOSED",
        skills: [],
        updatedAt: "2026-12-23T09:00:00Z",
      },
    });

    renderPage();

    expect(await screen.findByText(/Tin tuyển dụng đã đóng — hồ sơ đang ở chế độ chỉ xem/i)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Thêm vòng phỏng vấn/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Gửi thư mời nhận việc \(Offer\)/i })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Mở CV trong tab mới/i })).toBeInTheDocument();
  });
});
