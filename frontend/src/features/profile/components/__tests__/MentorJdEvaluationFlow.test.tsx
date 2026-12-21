import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { MentorJdEvaluationFlow } from "../MentorJdEvaluationFlow";
import { evaluationApi } from "@/api/endpoints/evaluation.api";

vi.mock("@/api/endpoints/evaluation.api", () => ({
  evaluationApi: {
    getAssignedJds: vi.fn(),
    getAssignedCandidatesForJd: vi.fn(),
    getJdEvaluationContext: vi.fn(),
    createEvaluation: vi.fn(),
    updateEvaluation: vi.fn(),
    submitEvaluation: vi.fn(),
  },
}));

vi.mock("sonner", () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  },
}));

function renderFlow() {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <MentorJdEvaluationFlow />
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("MentorJdEvaluationFlow", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(evaluationApi.getAssignedJds).mockResolvedValue({
      batches: [
        { batchId: "1212", batchName: "Đợt 1212", jdCount: 1, candidateCount: 1 },
      ],
      jds: [
        {
          jobId: "job-1",
          jobTitle: "Thực tập sinh Backend",
          position: "Backend Intern",
          companyId: "comp-1",
          companyName: "Công ty Cổ phần Rikkeisoft",
          visibility: "PRIVATE",
          iocBatchId: "1212",
          iocBatchName: "Đợt 1212",
          assignedToCurrentMentor: true,
          jdSkillCount: 2,
          candidateCount: 1,
          pendingEvalCount: 1,
          submittedEvalCount: 0,
        },
      ],
    });
    vi.mocked(evaluationApi.getAssignedCandidatesForJd).mockResolvedValue([
      {
        userId: "cand-1",
        fullName: "Khổng Thị Hà",
        email: "candidate30@rikkeijobs.test",
        classCode: "BE-01",
        batchIds: ["1212"],
        acceptedTasksCount: 3,
        finalScore: 86,
        latestEvaluationId: null,
        latestEvaluationStatus: "PENDING",
        submittedCount: 0,
        latestAverageScore: null,
      },
    ]);
    vi.mocked(evaluationApi.getJdEvaluationContext).mockResolvedValue({
      job: {
        jobId: "job-1",
        title: "Thực tập sinh Backend",
        position: "Backend Intern",
        companyId: "comp-1",
        companyName: "Công ty Cổ phần Rikkeisoft",
        visibility: "PRIVATE",
        iocBatchId: "1212",
        iocBatchName: "Đợt 1212",
        assignedMentorId: "mentor-1",
        assignedMentorName: "Phạm Minh Đức",
      },
      candidate: {
        userId: "cand-1",
        fullName: "Khổng Thị Hà",
        email: "candidate30@rikkeijobs.test",
        classCode: "BE-01",
      },
      iocSummary: {
        batchId: "1212",
        batchName: "Đợt 1212",
        groupName: "Nhóm BE",
        topicName: "Microservices",
        startDate: "2026-10-01",
        endDate: "2026-12-31",
        finalScore: 86,
        taskCount: 3,
        avgTaskScore: 85,
        tasks: [],
      },
      jdSkills: [
        {
          jobSkillRef: "JAVA",
          catalogSkillId: "skill-java",
          skillCode: "JAVA",
          skillName: "Java Core",
          required: true,
          minScore: 70,
          mappedToCatalog: true,
          candidateCurrentScore: 78,
          candidateCurrentLevel: "INTERMEDIATE",
        },
      ],
      existingDraft: null,
      submittedEvaluations: [],
    });
  });

  it("follows Step 1 (Batch & JD) -> Step 2 (Candidate in JD) -> Step 3 (Evaluate JD Skills)", async () => {
    renderFlow();

    expect(screen.getByText(/Bước 1: Chọn đợt thực tập IOC & JD đánh giá/i)).toBeInTheDocument();
    expect(screen.getByText(/Bước 2: Chọn ứng viên tham gia JD đã chọn/i)).toBeInTheDocument();

    const jdBtn = await screen.findByText("Thực tập sinh Backend");
    expect(evaluationApi.getAssignedCandidatesForJd).not.toHaveBeenCalled();

    fireEvent.click(jdBtn);

    const candBtn = await screen.findByText("Khổng Thị Hà");
    expect(evaluationApi.getAssignedCandidatesForJd).toHaveBeenCalledWith("job-1", "1212");

    fireEvent.click(candBtn);

    expect(await screen.findByText("Java Core")).toBeInTheDocument();
    expect(evaluationApi.getJdEvaluationContext).toHaveBeenCalledWith("job-1", "cand-1", "1212");
  });
});
