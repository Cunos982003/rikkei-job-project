import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HrInternalProposalsPage } from "@/pages/hr/HrInternalProposalsPage";
import { StaffInternalProposalsPage } from "@/pages/staff/StaffInternalProposalsPage";
import { StaffProposePrivateJdPage } from "@/pages/staff/StaffProposePrivateJdPage";
import {
  internalProposalsApi,
  type ProposalResponse,
} from "@/api/endpoints/internalProposals.api";
import { skillsApi } from "@/api/endpoints/skills.api";
import { evaluationApi } from "@/api/endpoints/evaluation.api";

function makeClient() {
  return new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
}

const baseDraft = {
  title: "Thực tập React Nội bộ",
  position: "Frontend Intern",
  level: "INTERN" as const,
  quantity: 2,
  workMode: "ONSITE" as const,
  deadline: "2026-12-31",
  skills: [{ skillId: "REACT", skillName: "React", required: true, minScore: 60 }],
};

describe("Bilateral Private JD Handshake Pages", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("lets HR edit or confirm when awaitingParty is HR, and locks confirmation when awaiting STAFF", async () => {
    const hrTurnProposal: ProposalResponse = {
      id: "prop-await-hr",
      companyId: "comp-1",
      companyName: "Rikkei",
      title: "Thực tập React Nội bộ",
      position: "Frontend Intern",
      iocBatchId: "IOC-K1",
      mentorId: "mentor-1",
      mentorName: "Mentor A",
      mentorEmail: "mentora@rikkei.test",
      status: "IN_DISCUSSION",
      createdByRole: "HR",
      awaitingParty: "HR",
      revisionCount: 1,
      jdDraft: baseDraft,
      createdAt: "2026-12-22T00:00:00Z",
      updatedAt: "2026-12-22T00:00:00Z",
      candidates: [{ userId: "cand-1", candidateName: "Nguyễn Văn A" }],
      messages: [],
    };
    const staffTurnProposal: ProposalResponse = {
      ...hrTurnProposal,
      id: "prop-await-staff",
      title: "Thực tập Backend Chờ Staff",
      jdDraft: { ...baseDraft, title: "Thực tập Backend Chờ Staff" },
      awaitingParty: "STAFF",
      revisionCount: 0,
      iocBatchId: null,
      mentorId: null,
      mentorEmail: null,
      mentorName: null,
      candidates: [],
    };

    vi.spyOn(internalProposalsApi, "listHrProposals").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: {
        items: [hrTurnProposal, staffTurnProposal],
        pagination: {
          page: 0,
          size: 20,
          totalElements: 2,
          totalPages: 1,
          isFirst: true,
          isLast: true,
          hasNext: false,
          hasPrevious: false,
        },
      },
      timestamp: new Date().toISOString(),
    });
    const confirmSpy = vi.spyOn(internalProposalsApi, "confirmProposal").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: { ...hrTurnProposal, status: "ACCEPTED", awaitingParty: null, createdJobId: "job-new-1" },
      timestamp: new Date().toISOString(),
    });

    render(
      <QueryClientProvider client={makeClient()}>
        <MemoryRouter initialEntries={["/hr/internal-proposals"]}>
          <Routes>
            <Route path="/hr/internal-proposals" element={<HrInternalProposalsPage />} />
            <Route path="/hr/jobs/new" element={<div>Form JD</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => {
      expect(screen.getByText("Thực tập React Nội bộ")).toBeInTheDocument();
    });

    expect(screen.getByRole("button", { name: /Chỉnh sửa JD \(gửi lại Staff\)/i })).toBeInTheDocument();
    const confirmBtn = screen.getByRole("button", { name: /Xác nhận & Tạo JD/i });
    expect(confirmBtn).toBeInTheDocument();
    expect(screen.getByText("Chờ Staff xác nhận")).toBeInTheDocument();

    fireEvent.click(confirmBtn);
    await waitFor(() => {
      expect(confirmSpy).toHaveBeenCalledWith("prop-await-hr");
    });
  });

  it("lets Staff setup IOC or confirm when awaitingParty is STAFF, and shows wait pill when awaiting HR", async () => {
    const staffSetupNeeded: ProposalResponse = {
      id: "prop-staff-setup",
      companyId: "comp-1",
      companyName: "Rikkei",
      title: "HR gửi JD Java",
      position: "Java Intern",
      status: "PENDING",
      createdByRole: "HR",
      awaitingParty: "STAFF",
      revisionCount: 0,
      jdDraft: { ...baseDraft, title: "HR gửi JD Java" },
      createdAt: "2026-12-22T00:00:00Z",
      updatedAt: "2026-12-22T00:00:00Z",
      candidates: [],
      messages: [],
    };
    const staffReadyConfirm: ProposalResponse = {
      ...staffSetupNeeded,
      id: "prop-staff-confirm",
      title: "HR sửa JD lần 2",
      jdDraft: { ...baseDraft, title: "HR sửa JD lần 2" },
      iocBatchId: "IOC-K2",
      mentorId: "mentor-2",
      mentorName: "Mentor B",
      mentorEmail: "mentorb@rikkei.test",
      status: "IN_DISCUSSION",
      revisionCount: 2,
      candidates: [{ userId: "cand-2", candidateName: "Trần Thị B" }],
    };
    const awaitingHrProposal: ProposalResponse = {
      ...staffReadyConfirm,
      id: "prop-wait-hr",
      title: "Đề xuất chờ HR",
      jdDraft: { ...baseDraft, title: "Đề xuất chờ HR" },
      awaitingParty: "HR",
    };

    vi.spyOn(internalProposalsApi, "listStaffProposals").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [staffSetupNeeded, staffReadyConfirm, awaitingHrProposal],
      timestamp: new Date().toISOString(),
    });
    const confirmSpy = vi.spyOn(internalProposalsApi, "confirmProposal").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: { ...staffReadyConfirm, status: "ACCEPTED", awaitingParty: null, createdJobId: "job-new-2" },
      timestamp: new Date().toISOString(),
    });

    render(
      <QueryClientProvider client={makeClient()}>
        <MemoryRouter initialEntries={["/staff/internal-proposals"]}>
          <Routes>
            <Route path="/staff/internal-proposals" element={<StaffInternalProposalsPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => {
      expect(screen.getByText("HR gửi JD Java")).toBeInTheDocument();
    });

    expect(screen.getByRole("button", { name: /Chọn Đợt, Mentor & Ứng viên/i })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Sửa Đợt \/ Mentor \/ Ứng viên/i })).toBeInTheDocument();
    expect(screen.getByText(/Chờ HR xử lý \/ xác nhận/i)).toBeInTheDocument();

    const staffConfirmBtn = screen.getByRole("button", { name: /Xác nhận & Tạo JD/i });
    fireEvent.click(staffConfirmBtn);
    await waitFor(() => {
      expect(confirmSpy).toHaveBeenCalledWith("prop-staff-confirm");
    });
  });

  it("lets Staff send only Company, HR, Batch, Mentor, and Candidates without prefilling JD or Step 2 skills", async () => {
    vi.spyOn(internalProposalsApi, "listActiveCompanies").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [{ id: "comp-1", name: "Rikkei Corp", city: "Hà Nội" }],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(internalProposalsApi, "listCompanyHrAccounts").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [{ id: "hr-1", email: "hr@rikkei.test", fullName: "HR Trang", status: "ACTIVE", locked: false }],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(internalProposalsApi, "listIocBatches").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [{ id: "IOC-K5", name: "IOC Khóa 5", status: "ACTIVE", durationWeeks: 12 }],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(internalProposalsApi, "listMentors").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [{ id: "mentor-1", email: "mentor@rikkei.test", fullName: "Mentor Minh" }],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(internalProposalsApi, "listCandidateEligibility").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [
        {
          userId: "cand-1",
          fullName: "Sinh viên A",
          email: "sva@rikkei.test",
          classCode: "K5-01",
          eligible: true,
          alreadyActiveInBatch: false,
          batchSuspended: false,
          globalRevoked: false,
        },
      ],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(skillsApi, "getSkills").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(evaluationApi, "getTemplates").mockResolvedValue([]);
    const proposeSpy = vi.spyOn(internalProposalsApi, "createStaffPrivateJdProposal").mockResolvedValue({
      success: true,
      statusCode: 201,
      message: "Created",
      data: {
        id: "prop-staff-minimal",
        companyId: "comp-1",
        companyName: "Rikkei Corp",
        title: "Đề xuất thực tập nội bộ — IOC-K5",
        position: "Thực tập sinh nội bộ IOC",
        status: "PENDING",
        createdByRole: "STAFF",
        awaitingParty: "HR",
        createdAt: "2026-12-22T00:00:00Z",
        updatedAt: "2026-12-22T00:00:00Z",
        candidates: [{ userId: "cand-1", candidateName: "Sinh viên A" }],
        messages: [],
      },
      timestamp: new Date().toISOString(),
    });

    render(
      <QueryClientProvider client={makeClient()}>
        <MemoryRouter initialEntries={["/staff/internal-proposals/new"]}>
          <Routes>
            <Route path="/staff/internal-proposals/new" element={<StaffProposePrivateJdPage />} />
            <Route path="/staff/internal-proposals" element={<div>Danh sách đề xuất Staff</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => {
      expect(screen.getByText(/Rikkei Corp/i)).toBeInTheDocument();
    });

    fireEvent.change(screen.getByLabelText(/1\. Chọn Công ty tiếp nhận/i), {
      target: { value: "comp-1" },
    });
    await waitFor(() => {
      expect(screen.getByText(/HR Trang/i)).toBeInTheDocument();
    });
    fireEvent.change(screen.getByLabelText(/2\. Chọn HR của công ty nhận đề xuất/i), {
      target: { value: "hr-1" },
    });
    fireEvent.change(screen.getByLabelText(/Đợt thực tập IOC/i), {
      target: { value: "IOC-K5" },
    });
    fireEvent.change(screen.getByLabelText(/Mentor phụ trách/i), {
      target: { value: "mentor-1" },
    });
    await waitFor(() => {
      expect(screen.getByText("Sinh viên A")).toBeInTheDocument();
    });
    fireEvent.click(screen.getByText("Sinh viên A"));

    fireEvent.click(screen.getByRole("button", { name: /Gửi cho HR kiểm tra & tạo JD/i }));

    await waitFor(() => {
      expect(proposeSpy).toHaveBeenCalledTimes(1);
    });
    const payload = proposeSpy.mock.calls[0][0];
    expect(payload.companyId).toBe("comp-1");
    expect(payload.targetHrId).toBe("hr-1");
    expect(payload.iocBatchId).toBe("IOC-K5");
    expect(payload.assignedMentorId).toBe("mentor-1");
    expect(payload.enrolledCandidateIds).toEqual(["cand-1"]);
    expect(payload.skills).toBeUndefined();
    expect(payload.title).toBeUndefined();
  });
});
