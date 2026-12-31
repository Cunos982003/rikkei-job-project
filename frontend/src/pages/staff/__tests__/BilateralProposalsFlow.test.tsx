import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HrInternalProposalsPage } from "@/pages/hr/HrInternalProposalsPage";
import { HrJobFormPage } from "@/pages/hr/HrJobFormPage";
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

function getFutureDateInput(daysAhead = 30): string {
  const future = new Date(Date.now() + daysAhead * 24 * 60 * 60 * 1000);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${future.getFullYear()}-${pad(future.getMonth() + 1)}-${pad(future.getDate())}`;
}

const baseDraft = {
  title: "Thực tập React Nội bộ",
  position: "Frontend Intern",
  level: "INTERN" as const,
  quantity: 2,
  workMode: "ONSITE" as const,
  deadline: getFutureDateInput(30),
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

    expect(screen.getByRole("button", { name: /Sửa đề xuất JD/i })).toBeInTheDocument();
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
            <Route path="/staff/internal-proposals/:id/edit" element={<div>Trang sửa đề xuất Staff</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => {
      expect(screen.getByText("HR gửi JD Java")).toBeInTheDocument();
    });

    expect(screen.getByRole("button", { name: /Chọn Đợt, Mentor & Sửa đề xuất/i })).toBeInTheDocument();
    const editBtn = screen.getByRole("button", { name: /Sửa đề xuất \(JD & Thực tập\)/i });
    expect(editBtn).toBeInTheDocument();
    expect(screen.getByText(/Chờ HR xử lý \/ xác nhận/i)).toBeInTheDocument();

    const staffConfirmBtn = screen.getByRole("button", { name: /Xác nhận & Tạo JD/i });
    fireEvent.click(staffConfirmBtn);
    await waitFor(() => {
      expect(confirmSpy).toHaveBeenCalledWith("prop-staff-confirm");
    });

    // Click nút sửa đề xuất phải chuyển sang trang mới (/staff/internal-proposals/:id/edit), không mở pop-up form
    fireEvent.click(editBtn);
    await waitFor(() => {
      expect(screen.getByText("Trang sửa đề xuất Staff")).toBeInTheDocument();
    });
  });

  it("lets Staff edit both Internship setup and JD details on the dedicated edit route", async () => {
    const existingProposal: ProposalResponse = {
      id: "prop-edit-1",
      companyId: "comp-1",
      companyName: "Rikkei Corp",
      targetHrId: "hr-1",
      targetHrName: "HR Trang",
      targetHrEmail: "hr@rikkei.test",
      title: "Thực tập React IOC",
      position: "Frontend Intern",
      iocBatchId: "IOC-K5",
      iocBatchName: "IOC Khóa 5",
      durationWeeks: 12,
      mentorId: "mentor-1",
      mentorName: "Mentor Minh",
      mentorEmail: "mentor@rikkei.test",
      status: "IN_DISCUSSION",
      createdByRole: "HR",
      awaitingParty: "STAFF",
      revisionCount: 1,
      jdDraft: {
        ...baseDraft,
        title: "Thực tập React IOC",
        position: "Frontend Intern",
        salaryMin: 3000000,
        salaryMax: 5000000,
      },
      createdAt: "2026-12-22T00:00:00Z",
      updatedAt: "2026-12-22T00:00:00Z",
      candidates: [{ userId: "cand-1", candidateName: "Sinh viên A", candidateEmail: "sva@rikkei.test" }],
      messages: [],
    };

    vi.spyOn(internalProposalsApi, "getProposalDetail").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: existingProposal,
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(internalProposalsApi, "listIocBatches").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [
        { id: "IOC-K5", name: "IOC Khóa 5", status: "ACTIVE", durationWeeks: 12 },
        { id: "IOC-K6", name: "IOC Khóa 6", status: "ACTIVE", durationWeeks: 16 },
      ],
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
      data: [{ id: "REACT", code: "REACT", name: "React", group: "FRONTEND" }],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(evaluationApi, "getTemplates").mockResolvedValue([]);
    const reviewSpy = vi.spyOn(internalProposalsApi, "reviewProposalByStaff").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: { ...existingProposal, awaitingParty: "HR", revisionCount: 2 },
      timestamp: new Date().toISOString(),
    });

    render(
      <QueryClientProvider client={makeClient()}>
        <MemoryRouter initialEntries={["/staff/internal-proposals/prop-edit-1/edit"]}>
          <Routes>
            <Route path="/staff/internal-proposals/:id/edit" element={<StaffProposePrivateJdPage />} />
            <Route path="/staff/internal-proposals" element={<div>Danh sách đề xuất Staff</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => {
      expect(screen.getByDisplayValue("Thực tập React IOC")).toBeInTheDocument();
      expect(screen.getByText(/IOC Khóa 6/i)).toBeInTheDocument();
    });

    // Staff sửa cả thông tin khóa thực tập (đổi Đợt IOC) lẫn thông tin JD (đổi Tiêu đề)
    fireEvent.change(screen.getByLabelText(/Đợt thực tập IOC/i), {
      target: { value: "IOC-K6" },
    });
    fireEvent.change(screen.getByLabelText(/Tiêu đề tin tuyển dụng/i), {
      target: { value: "Thực tập React IOC (Staff đề xuất sửa)" },
    });

    fireEvent.click(screen.getByRole("button", { name: /Tiếp tục: Kỹ năng yêu cầu/i }));
    await waitFor(() => {
      expect(screen.getByRole("button", { name: /Lưu thay đổi \(JD & Thực tập\)/i })).toBeInTheDocument();
    });
    fireEvent.click(screen.getByRole("button", { name: /Lưu thay đổi \(JD & Thực tập\)/i }));

    await waitFor(() => {
      expect(reviewSpy).toHaveBeenCalledTimes(1);
    });
    const [calledId, payload] = reviewSpy.mock.calls[0];
    expect(calledId).toBe("prop-edit-1");
    expect(payload.iocBatchId).toBe("IOC-K6");
    expect(payload.jdDraft?.title).toBe("Thực tập React IOC (Staff đề xuất sửa)");
    expect(payload.jdDraft?.skills?.some((s) => s.required)).toBe(true);
  });

  it("shows read-only Staff internship info to HR on HrJobFormPage while letting HR edit JD details", async () => {
    const staffProposed: ProposalResponse = {
      id: "prop-hr-view-1",
      companyId: "comp-1",
      companyName: "Rikkei Corp",
      title: "Thực tập Java Backend",
      position: "Backend Intern",
      iocBatchId: "IOC-K8",
      iocBatchName: "IOC Khóa 8",
      durationWeeks: 14,
      mentorId: "mentor-9",
      mentorName: "Mentor Hùng",
      mentorEmail: "hung@rikkei.test",
      evaluationTemplateId: "tpl-1",
      evaluationTemplateName: "Mẫu Backend K8",
      status: "IN_DISCUSSION",
      createdByRole: "STAFF",
      awaitingParty: "HR",
      revisionCount: 1,
      jdDraft: {
        ...baseDraft,
        title: "Thực tập Java Backend",
        position: "Backend Intern",
      },
      createdAt: "2026-12-22T00:00:00Z",
      updatedAt: "2026-12-22T00:00:00Z",
      candidates: [{ userId: "cand-9", candidateName: "Lê Văn C", candidateEmail: "lvc@rikkei.test" }],
      messages: [],
    };

    vi.spyOn(internalProposalsApi, "getProposalDetail").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: staffProposed,
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(skillsApi, "getSkills").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [{ id: "REACT", code: "REACT", name: "React", group: "FRONTEND" }],
      timestamp: new Date().toISOString(),
    });

    render(
      <QueryClientProvider client={makeClient()}>
        <MemoryRouter initialEntries={["/hr/jobs/new?proposalId=prop-hr-view-1&visibility=PRIVATE&type=INTERNSHIP"]}>
          <Routes>
            <Route path="/hr/jobs/new" element={<HrJobFormPage />} />
            <Route path="/hr/internal-proposals" element={<div>Đề xuất HR</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => {
      expect(screen.getByText(/Chỉ xem — do Staff thiết lập/i)).toBeInTheDocument();
    });
    expect(screen.getByText(/IOC Khóa 8 \(IOC-K8\)/i)).toBeInTheDocument();
    expect(screen.getByText(/Mentor Hùng/i)).toBeInTheDocument();
    expect(screen.getByText(/Mẫu Backend K8/i)).toBeInTheDocument();
    expect(screen.getByText("Lê Văn C")).toBeInTheDocument();
    // HR không có input chỉnh sửa Đợt thực tập / Mentor
    expect(screen.queryByLabelText(/Đợt thực tập IOC/i)).not.toBeInTheDocument();
    expect(screen.queryByLabelText(/Mentor phụ trách/i)).not.toBeInTheDocument();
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

  it("refreshes StaffProposePrivateJdPage inputs automatically when stale cached revision is replaced by newer server revision", async () => {
    const rev0: ProposalResponse = {
      id: "prop-stale-staff",
      companyId: "comp-1",
      companyName: "Rikkei Corp",
      title: "Tiêu đề vòng 0 cũ",
      position: "Intern V0",
      iocBatchId: "IOC-K5",
      mentorId: "mentor-1",
      mentorName: "Mentor Minh",
      mentorEmail: "mentor@rikkei.test",
      status: "IN_DISCUSSION",
      createdByRole: "HR",
      awaitingParty: "STAFF",
      revisionCount: 0,
      jdDraft: { ...baseDraft, title: "Tiêu đề vòng 0 cũ", position: "Intern V0" },
      createdAt: "2026-12-22T00:00:00Z",
      updatedAt: "2026-12-22T01:00:00Z",
      candidates: [{ userId: "cand-1", candidateName: "Sinh viên A" }],
      messages: [],
    };
    const rev1: ProposalResponse = {
      ...rev0,
      title: "Tiêu đề vòng 1 mới từ HR",
      position: "Intern V1 Mới",
      revisionCount: 1,
      updatedAt: "2026-12-22T02:00:00Z",
      jdDraft: { ...baseDraft, title: "Tiêu đề vòng 1 mới từ HR", position: "Intern V1 Mới" },
    };

    const qc = new QueryClient({
      defaultOptions: { queries: { retry: false, staleTime: 60_000 } },
    });
    // Cố tình đặt sẵn cache vòng 0 vào queryClient (giống tình huống người dùng từng mở đề xuất trước đó)
    qc.setQueryData(["internal-proposal-detail", rev0.id], rev0);

    vi.spyOn(internalProposalsApi, "getProposalDetail").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: rev1,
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
      data: [{
        userId: "cand-1",
        fullName: "Sinh viên A",
        email: "sva@rikkei.test",
        eligible: true,
        alreadyActiveInBatch: false,
        batchSuspended: false,
        globalRevoked: false,
      }],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(skillsApi, "getSkills").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [{ id: "REACT", code: "REACT", name: "React", group: "FRONTEND" }],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(evaluationApi, "getTemplates").mockResolvedValue([]);

    render(
      <QueryClientProvider client={qc}>
        <MemoryRouter initialEntries={["/staff/internal-proposals/prop-stale-staff/edit"]}>
          <Routes>
            <Route path="/staff/internal-proposals/:id/edit" element={<StaffProposePrivateJdPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => {
      expect(screen.getByDisplayValue("Tiêu đề vòng 1 mới từ HR")).toBeInTheDocument();
      expect(screen.getByDisplayValue("Intern V1 Mới")).toBeInTheDocument();
    });
  });

  it("refreshes HrJobFormPage inputs and internship summary when stale cached revision is replaced by newer server revision", async () => {
    const rev0: ProposalResponse = {
      id: "prop-stale-hr",
      companyId: "comp-1",
      companyName: "Rikkei Corp",
      title: "JD HR vòng 0",
      position: "Backend V0",
      iocBatchId: "IOC-K1",
      iocBatchName: "IOC Khóa 1",
      mentorId: "mentor-1",
      mentorName: "Mentor Cũ",
      mentorEmail: "old@rikkei.test",
      status: "IN_DISCUSSION",
      createdByRole: "HR",
      awaitingParty: "HR",
      revisionCount: 0,
      jdDraft: { ...baseDraft, title: "JD HR vòng 0", position: "Backend V0" },
      createdAt: "2026-12-22T00:00:00Z",
      updatedAt: "2026-12-22T01:00:00Z",
      candidates: [{ userId: "cand-1", candidateName: "Ứng viên 1" }],
      messages: [],
    };
    const rev1: ProposalResponse = {
      ...rev0,
      title: "JD Staff cập nhật vòng 1",
      position: "Backend V1 Mới",
      iocBatchId: "IOC-K9",
      iocBatchName: "IOC Khóa 9",
      mentorName: "Mentor Mới",
      mentorEmail: "new@rikkei.test",
      revisionCount: 1,
      updatedAt: "2026-12-22T02:00:00Z",
      jdDraft: { ...baseDraft, title: "JD Staff cập nhật vòng 1", position: "Backend V1 Mới" },
      candidates: [
        { userId: "cand-1", candidateName: "Ứng viên 1" },
        { userId: "cand-2", candidateName: "Ứng viên Mới" },
      ],
    };

    const qc = new QueryClient({
      defaultOptions: { queries: { retry: false, staleTime: 60_000 } },
    });
    qc.setQueryData(["internal-proposal-detail", rev0.id], rev0);

    vi.spyOn(internalProposalsApi, "getProposalDetail").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: rev1,
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(skillsApi, "getSkills").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [{ id: "REACT", code: "REACT", name: "React", group: "FRONTEND" }],
      timestamp: new Date().toISOString(),
    });

    render(
      <QueryClientProvider client={qc}>
        <MemoryRouter initialEntries={["/hr/jobs/new?proposalId=prop-stale-hr&visibility=PRIVATE&type=INTERNSHIP"]}>
          <Routes>
            <Route path="/hr/jobs/new" element={<HrJobFormPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => {
      expect(screen.getByDisplayValue("JD Staff cập nhật vòng 1")).toBeInTheDocument();
      expect(screen.getByDisplayValue("Backend V1 Mới")).toBeInTheDocument();
      expect(screen.getByText(/IOC Khóa 9 \(IOC-K9\)/i)).toBeInTheDocument();
      expect(screen.getByText("Ứng viên Mới")).toBeInTheDocument();
    });
  });

  it("shows 'Không đổi • Xác nhận tạo JD' and calls confirmProposal when Staff makes no changes", async () => {
    const existingProposal: ProposalResponse = {
      id: "prop-nochange-1",
      companyId: "comp-1",
      companyName: "Rikkei Corp",
      title: "Thực tập React IOC",
      position: "Frontend Intern",
      iocBatchId: "IOC-K5",
      iocBatchName: "IOC Khóa 5",
      durationWeeks: 12,
      mentorId: "mentor-1",
      mentorName: "Mentor A",
      evaluationTemplateId: "tpl-1",
      evaluationTemplateName: "Mẫu chuẩn Frontend",
      createdByRole: "HR",
      awaitingParty: "STAFF",
      revisionCount: 1,
      status: "IN_DISCUSSION",
      jdDraft: {
        title: "Thực tập React IOC",
        position: "Frontend Intern",
        level: "INTERN",
        quantity: 2,
        city: "Hà Nội",
        workMode: "ONSITE",
        deadline: getFutureDateInput(45),
        skills: [{ skillId: "REACT", skillCode: "REACT", skillName: "React", required: true, minScore: 65 }],
      },
      candidates: [{ userId: "cand-1", candidateName: "Nguyễn Văn An", candidateEmail: "an@rikkei.test" }],
      messages: [],
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
    };

    vi.spyOn(internalProposalsApi, "getProposalDetail").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: existingProposal,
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
      data: [{ id: "mentor-1", fullName: "Mentor A", email: "mentor@rikkei.test" }],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(internalProposalsApi, "listCandidateEligibility").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [
        {
          userId: "cand-1",
          fullName: "Nguyễn Văn An",
          email: "an@rikkei.test",
          classCode: "K5-01",
          eligible: true,
          alreadyActiveInBatch: false,
          batchSuspended: false,
          globalRevoked: false,
        },
      ],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(evaluationApi, "getTemplates").mockResolvedValue([]);
    vi.spyOn(skillsApi, "getSkills").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [{ id: "REACT", code: "REACT", name: "React", group: "FRONTEND" }],
      timestamp: new Date().toISOString(),
    });

    const confirmSpy = vi.spyOn(internalProposalsApi, "confirmProposal").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: { ...existingProposal, status: "ACCEPTED", awaitingParty: null, createdJobId: "job-new-1" },
      timestamp: new Date().toISOString(),
    });
    const reviewSpy = vi.spyOn(internalProposalsApi, "reviewProposalByStaff");

    render(
      <QueryClientProvider client={makeClient()}>
        <MemoryRouter initialEntries={["/staff/internal-proposals/prop-nochange-1/edit"]}>
          <Routes>
            <Route path="/staff/internal-proposals/:id/edit" element={<StaffProposePrivateJdPage />} />
            <Route path="/staff/internal-proposals" element={<div>Danh sách đề xuất Staff</div>} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    await waitFor(() => {
      expect(screen.getByDisplayValue("Thực tập React IOC")).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole("button", { name: /Tiếp tục: Kỹ năng yêu cầu/i }));
    const confirmBtn = await screen.findByRole("button", { name: /Không đổi • Xác nhận tạo JD/i });
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(confirmSpy).toHaveBeenCalledWith("prop-nochange-1");
    });
    expect(reviewSpy).not.toHaveBeenCalled();
  });
});
