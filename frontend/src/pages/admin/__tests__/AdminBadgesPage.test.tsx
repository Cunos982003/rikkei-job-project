import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { AdminBadgesPage } from "../AdminBadgesPage";
import { adminBadgeApi } from "@/api/endpoints/admin-badge.api";
import { profileApi } from "@/api/endpoints/profile.api";

describe("AdminBadgesPage filter and sort controls", () => {
  beforeEach(() => {
    vi.spyOn(adminBadgeApi, "getRules").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: [
        {
          id: "rule-1",
          code: "JAVA_MASTER",
          skillName: "Java",
          minScore: 80,
          needInternshipTask: false,
        },
        {
          id: "rule-2",
          code: "REACT_PRO",
          skillName: "React",
          minScore: 75,
          needInternshipTask: false,
        },
      ],
    });

    vi.spyOn(adminBadgeApi, "searchCandidates").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: [
        {
          userId: "u-2",
          fullName: "Nguyễn Văn B",
          email: "b@rikkeijobs.test",
          classCode: "FE-02",
        },
        {
          userId: "u-1",
          fullName: "Trần Văn A",
          email: "a@rikkeijobs.test",
          classCode: "BE-01",
        },
      ],
    });

    vi.spyOn(adminBadgeApi, "getHistory").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: [
        {
          id: "bh-1",
          userId: "u-2",
          badgeRuleId: "rule-1",
          badgeCode: "JAVA_MASTER",
          skillName: "Java",
          grantedType: "AUTO",
          grantedAt: "2026-12-01T10:00:00Z",
          revokedAt: null,
          grantReason: "Đạt chuẩn tự động",
          revokeReason: null,
          active: true,
        },
        {
          id: "bh-2",
          userId: "u-2",
          badgeRuleId: "rule-2",
          badgeCode: "REACT_PRO",
          skillName: "React",
          grantedType: "MANUAL",
          grantedAt: "2026-12-10T10:00:00Z",
          revokedAt: "2026-12-12T10:00:00Z",
          grantReason: "Admin trao thử",
          revokeReason: "Cấp nhầm",
          active: false,
        },
      ],
    });

    vi.spyOn(profileApi, "getUserCompetency").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        userId: "u-2",
        overallScore: 80,
        level: "INTERMEDIATE",
        verifiedSkillCount: 0,
        skills: [],
        badges: [],
      },
    });
    vi.spyOn(adminBadgeApi, "getSkillAdjustments").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: [],
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("sorts candidates and filters + sorts candidate badges and history", async () => {
    render(<AdminBadgesPage />);

    expect(await screen.findByText("Nguyễn Văn B")).toBeInTheDocument();
    expect(screen.getByText("Trần Văn A")).toBeInTheDocument();

    // Sort candidates by Email A -> Z -> Trần Văn A (a@...) moves before Nguyễn Văn B (b@...)
    const candidateSortSelect = screen.getByLabelText("Sắp xếp ứng viên");
    fireEvent.change(candidateSortSelect, { target: { value: "EMAIL_ASC" } });

    const candidateRows = screen.getAllByRole("row").slice(1, 3);
    expect(candidateRows[0]).toHaveTextContent("a@rikkeijobs.test");
    expect(candidateRows[1]).toHaveTextContent("b@rikkeijobs.test");

    // Select candidate Nguyễn Văn B to inspect badge filters & sorting
    const selectButtons = screen.getAllByRole("button", { name: /Chọn ứng viên/i });
    fireEvent.click(selectButtons[1]);

    expect(await screen.findByText(/Huy hiệu đang sở hữu \(1\)/i)).toBeInTheDocument();
    expect(screen.getByText(/Lịch sử trao và thu hồi \(2\)/i)).toBeInTheDocument();

    // Filter badge history by status REVOKED -> hides active cards section and keeps only REACT_PRO
    fireEvent.change(screen.getByLabelText("Lọc trạng thái huy hiệu"), {
      target: { value: "REVOKED" },
    });
    expect(screen.queryByRole("heading", { name: /Huy hiệu đang sở hữu/i })).not.toBeInTheDocument();
    expect(screen.getByText(/Lịch sử trao và thu hồi \(1 \/ 2\)/i)).toBeInTheDocument();
    expect(screen.getByText("REACT_PRO – React")).toBeInTheDocument();

    // Reset filter and filter by MANUAL type
    fireEvent.click(screen.getByRole("button", { name: "Đặt lại" }));
    fireEvent.change(screen.getByLabelText("Lọc loại cấp huy hiệu"), {
      target: { value: "MANUAL" },
    });
    await waitFor(() =>
      expect(screen.getByText(/Lịch sử trao và thu hồi \(1 \/ 2\)/i)).toBeInTheDocument()
    );
  });
});
