import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { profileApi, type CompetencyProfileData } from "@/api/endpoints/profile.api";
import { OverallCompetencyBlock } from "../OverallCompetencyBlock";

function renderWithQuery(ui: React.ReactNode) {
  const client = new QueryClient({
    defaultOptions: {
      queries: { retry: false },
    },
  });
  return render(<QueryClientProvider client={client}>{ui}</QueryClientProvider>);
}

const mockCompetencyData: CompetencyProfileData = {
  userId: "user-1",
  overallScore: 87,
  level: "Vững",
  verifiedSkillCount: 1,
  badges: [
    {
      id: "rule-java",
      code: "BR-JAVA-EXPERT",
      name: "Java Thành thạo",
      icon: "☕",
      ruleDescription: "Đạt điểm Java >= 85 từ ít nhất 2 nguồn xác thực",
      granted: true,
      grantedType: "AUTO",
      grantedAt: "2026-12-10T10:00:00Z",
      revokedAt: null,
      grantReason: "Đạt điều kiện tự động: Java Thành thạo",
      revokeReason: null,
    },
    {
      id: "rule-ioc",
      code: "BR-IOC-COMPLETE",
      name: "Hoàn thành IOC",
      icon: "🚀",
      ruleDescription: "Hoàn thành kỳ thực tập IOC với điểm tổng kết >= 7.0",
      granted: false,
      grantedType: null,
      grantedAt: null,
      revokedAt: "2026-12-12T10:00:00Z",
      grantReason: null,
      revokeReason: "Không còn đáp ứng điều kiện tự động",
    },
  ],
  skills: [
    {
      skillId: "skill-java",
      skillCode: "JAVA",
      skillName: "Java Core",
      group: "Backend",
      verifiedScore: 87,
      selfScore: 90,
      level: "Vững",
      manuallyAdjusted: true,
      adjustmentReason: "Cộng điểm phúc khảo",
      adjustedAt: "2026-12-11T09:00:00Z",
      contributions: [
        { source: "LMS", score: 90, sourceWeight: 40, effectiveSharePercent: 47.06, evidenceCount: 1 },
        { source: "EXAM", score: 85, sourceWeight: 35, effectiveSharePercent: 41.18, evidenceCount: 1 },
        { source: "MENTOR", score: 80, sourceWeight: 10, effectiveSharePercent: 11.76, evidenceCount: 1 },
      ],
    },
  ],
};

describe("OverallCompetencyBlock", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it("renders overall composite score, badges, source contributions, and badge rule modal", async () => {
    vi.spyOn(profileApi, "getMyCompetency").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: mockCompetencyData,
      timestamp: "2026-12-15T00:00:00Z",
    });

    renderWithQuery(<OverallCompetencyBlock />);

    await waitFor(() => {
      expect(screen.getByText("87")).toBeInTheDocument();
    });

    expect(screen.getByText("Bậc: Vững")).toBeInTheDocument();
    expect(screen.getByText("Java Thành thạo")).toBeInTheDocument();
    expect(screen.getByText("Hoàn thành IOC")).toBeInTheDocument();
    expect(screen.getByText("Chỉnh tay bởi Admin")).toBeInTheDocument();
    expect(screen.getByText(/Cộng điểm phúc khảo/)).toBeInTheDocument();
    expect(screen.getByText(/đóng góp 47.06%/)).toBeInTheDocument();

    // Open badge condition modal
    fireEvent.click(screen.getByText("Java Thành thạo"));
    await waitFor(() => {
      expect(screen.getByText("Đạt điểm Java >= 85 từ ít nhất 2 nguồn xác thực")).toBeInTheDocument();
    });
  });

  it("calls getUserCompetency when userId prop is provided", async () => {
    const spy = vi.spyOn(profileApi, "getUserCompetency").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: mockCompetencyData,
      timestamp: "2026-12-15T00:00:00Z",
    });

    renderWithQuery(<OverallCompetencyBlock userId="candidate-123" />);

    await waitFor(() => {
      expect(spy).toHaveBeenCalledWith("candidate-123");
      expect(screen.getByText("87")).toBeInTheDocument();
    });
  });
});
