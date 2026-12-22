import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Outlet, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { SkillsPage } from "../SkillsPage";
import { profileApi } from "@/api/endpoints/profile.api";
import { useAuthStore } from "@/store/useAuthStore";
import type { CareerOutletContext } from "@/features/career/CareerLayout";

function renderSkillsPage(
  recommendations: CareerOutletContext["recommendations"],
  topJobs: CareerOutletContext["topJobs"] = recommendations,
) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  const outletContext: CareerOutletContext = {
    recommendations,
    topJobs,
    isLoading: false,
    isSuccess: true,
    error: null,
    refetch: vi.fn(),
    limit: 10,
    setLimit: vi.fn(),
  };

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={["/candidate/career/skills"]}>
        <Routes>
          <Route element={<Outlet context={outletContext} />}>
            <Route path="/candidate/career/skills" element={<SkillsPage />} />
          </Route>
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("SkillsPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    useAuthStore.setState({
      user: {
        id: "cand-1",
        email: "cand@rikkei.vn",
        fullName: "Thiều Thị Oanh",
        role: "CANDIDATE",
      },
      accessToken: "token",
      isAuthenticated: true,
      isLoading: false,
    });
  });

  it("prioritizes verified skills from profile and recommendations on the chart instead of hiding them under top-10 zero gaps", async () => {
    vi.spyOn(profileApi, "getMySkills").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-22T00:00:00Z",
      data: [
        {
          skillId: "sk-js",
          skillCode: "JAVASCRIPT",
          skillName: "JavaScript",
          group: "FRONTEND",
          verifiedScore: 89,
          selfScore: null,
          level: "Vững",
          evidences: [],
        },
        {
          skillId: "sk-html",
          skillCode: "HTML_CSS",
          skillName: "HTML/CSS",
          group: "FRONTEND",
          verifiedScore: 85,
          selfScore: null,
          level: "Vững",
          evidences: [],
        },
      ],
    });

    const fillerGaps = Array.from({ length: 11 }, (_, i) => ({
      skillName: `Unmatched Skill ${i + 1}`,
      verifiedIndex: null,
      requiredIndex: 80 - i,
      gap: 80 - i,
      required: true,
    }));

    renderSkillsPage([
      {
        jobId: "job-1",
        jobTitle: "Fullstack Developer",
        companyName: "Rikkei",
        score: 75,
        explanation: "",
        createdAt: "2026-12-22T00:00:00Z",
        missingRequiredSkills: [],
        skillGaps: [
          ...fillerGaps,
          {
            skillName: "JavaScript",
            verifiedIndex: null,
            requiredIndex: 60,
            gap: 60,
            required: true,
          },
          {
            skillName: "HTML / CSS",
            verifiedIndex: null,
            requiredIndex: 50,
            gap: 50,
            required: false,
          },
          {
            skillName: "React",
            verifiedIndex: 82,
            requiredIndex: 70,
            gap: 0,
            required: true,
          },
        ],
      },
    ]);

    // Before selecting a job, neither the upper chart nor the lower table renders comparison data
    expect(screen.getByText(/Chưa chọn công việc để so sánh/i)).toBeInTheDocument();
    expect(screen.queryByText("Chỉ số hiện tại và mức yêu cầu")).not.toBeInTheDocument();
    expect(screen.queryByText("Chi tiết khoảng trống")).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Tìm và chọn công việc để so sánh/i }));
    fireEvent.click(screen.getByRole("option", { name: /Fullstack Developer/i }));
    fireEvent.click(screen.getByRole("button", { name: /^Xong$/i }));

    await waitFor(() => {
      expect(screen.getAllByText("JavaScript").length).toBeGreaterThanOrEqual(1);
    });
    expect(await screen.findByText("89/100")).toBeInTheDocument();
    expect(screen.getByText("85/100")).toBeInTheDocument();
    expect(screen.getByText("82/100")).toBeInTheDocument();
    expect(screen.getAllByText("HTML / CSS").length).toBeGreaterThanOrEqual(1);
    expect(screen.queryByText("Hồ sơ năng lực")).not.toBeInTheDocument();
    expect(screen.getAllByText("React").length).toBeGreaterThanOrEqual(1);

    // Filter to verified skills only (lazy chart resolves asynchronously)
    fireEvent.click(screen.getByRole("button", { name: /Đã xác thực \(3\)/i }));
    expect(await screen.findByText("89")).toBeInTheDocument();
    expect(screen.getByText("85")).toBeInTheDocument();
    expect(screen.getByText("82")).toBeInTheDocument();
  });

  it("allows selecting specific jobs to compare their requirements against candidate skills", async () => {
    vi.spyOn(profileApi, "getMySkills").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-22T00:00:00Z",
      data: [
        {
          skillId: "sk-react",
          skillCode: "REACT",
          skillName: "React",
          group: "FRONTEND",
          verifiedScore: 82,
          selfScore: null,
          level: "Vững",
          evidences: [],
        },
        {
          skillId: "sk-ts",
          skillCode: "TYPESCRIPT",
          skillName: "TypeScript",
          group: "FRONTEND",
          verifiedScore: 87,
          selfScore: null,
          level: "Vững",
          evidences: [],
        },
      ],
    });

    const jobFe = {
      jobId: "job-fe",
      jobTitle: "Frontend React Developer",
      companyName: "Viettel",
      score: 100,
      explanation: "",
      createdAt: "2026-12-22T00:00:00Z",
      missingRequiredSkills: [],
      skillGaps: [
        {
          skillName: "React",
          verifiedIndex: 82,
          requiredIndex: 70,
          gap: 0,
          required: true,
        },
        {
          skillName: "TypeScript",
          verifiedIndex: 87,
          requiredIndex: 65,
          gap: 0,
          required: true,
        },
      ],
    };

    const jobBe = {
      jobId: "job-be",
      jobTitle: "Backend Java Developer",
      companyName: "Rikkei",
      score: 10,
      explanation: "",
      createdAt: "2026-12-22T00:00:00Z",
      missingRequiredSkills: ["Java Core", "Spring Boot"],
      skillGaps: [
        {
          skillName: "Java Core",
          verifiedIndex: 0,
          requiredIndex: 80,
          gap: 80,
          required: true,
        },
        {
          skillName: "Spring Boot",
          verifiedIndex: 0,
          requiredIndex: 75,
          gap: 75,
          required: true,
        },
      ],
    };

    renderSkillsPage([jobBe], [jobFe, jobBe]);

    expect(screen.getByText(/Chưa chọn công việc để so sánh/i)).toBeInTheDocument();
    expect(screen.queryByText("Chỉ số hiện tại và mức yêu cầu")).not.toBeInTheDocument();
    expect(screen.queryByText("Chi tiết khoảng trống")).not.toBeInTheDocument();
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();

    // Open searchable dropdown & filter by company
    const trigger = screen.getByRole("button", { name: /Tìm và chọn công việc để so sánh/i });
    fireEvent.click(trigger);
    expect(screen.getByRole("listbox")).toBeInTheDocument();

    const searchInput = screen.getByLabelText("Tìm công việc để so sánh");
    fireEvent.change(searchInput, { target: { value: "Viettel" } });
    expect(screen.queryByRole("option", { name: /Backend Java Developer/i })).not.toBeInTheDocument();

    const feOption = screen.getByRole("option", { name: /Frontend React Developer/i });
    expect(feOption).toHaveAttribute("aria-selected", "false");
    fireEvent.click(feOption);
    expect(feOption).toHaveAttribute("aria-selected", "true");

    fireEvent.click(screen.getByRole("button", { name: /^Xong$/i }));
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText("Chỉ số hiện tại và mức yêu cầu")).toBeInTheDocument();
    });
    expect(screen.getByText("Chi tiết khoảng trống")).toBeInTheDocument();
    expect(screen.getByText("Đã chọn 1 công việc")).toBeInTheDocument();
    expect(screen.queryByText("Java Core")).not.toBeInTheDocument();
    expect(screen.getAllByText("React").length).toBeGreaterThanOrEqual(1);
    expect(screen.getAllByText("TypeScript").length).toBeGreaterThanOrEqual(1);

    // Remove via selected chip
    fireEvent.click(screen.getByRole("button", { name: /Bỏ chọn Frontend React Developer/i }));
    expect(screen.getByText(/Chưa chọn công việc để so sánh/i)).toBeInTheDocument();
    expect(screen.queryByText("Chỉ số hiện tại và mức yêu cầu")).not.toBeInTheDocument();
    expect(screen.queryByText("Chi tiết khoảng trống")).not.toBeInTheDocument();

    // Select all
    fireEvent.click(screen.getByRole("button", { name: /Chọn tất cả \(2\)/i }));

    await waitFor(() => {
      expect(screen.getAllByText("Java Core").length).toBeGreaterThanOrEqual(1);
    });
    expect(screen.getAllByText("React").length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText("Đã chọn 2 công việc")).toBeInTheDocument();
  });
});
