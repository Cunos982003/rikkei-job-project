import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { AxiosError, AxiosHeaders } from "axios";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import {
  selfAssessmentApi,
  type SelfAssessmentTemplate,
  type SkillComparisonItem,
} from "@/api/endpoints/self-assessment.api";
import SelfAssessmentPage from "../SelfAssessmentPage";
import SkillComparisonPage from "../SkillComparisonPage";

const mockNavigate = vi.fn();

vi.mock("react-router-dom", async () => {
  const actual = await vi.importActual<typeof import("react-router-dom")>(
    "react-router-dom"
  );
  return {
    ...actual,
    useNavigate: () => mockNavigate,
  };
});

vi.mock("sonner", () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
  },
}));

function renderWithProviders(ui: React.ReactNode) {
  const client = new QueryClient({
    defaultOptions: {
      queries: { retry: false },
    },
  });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>{ui}</MemoryRouter>
    </QueryClientProvider>
  );
}

const sampleTemplate: SelfAssessmentTemplate = {
  templateId: "11111111-1111-1111-1111-111111111111",
  name: "Java Backend – Thực tập",
  skills: [
    {
      skillId: "22222222-2222-2222-2222-222222222201",
      skillName: "Java",
      description: "OOP, Collections, Stream API",
    },
    {
      skillId: "22222222-2222-2222-2222-222222222202",
      skillName: "SQL",
      description: "Thiết kế CSDL và truy vấn",
    },
  ],
};

describe("SelfAssessmentPage (DG-02)", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockNavigate.mockReset();
  });

  it("renders sliders and note inputs and submits self-assessment payload", async () => {
    vi.spyOn(selfAssessmentApi, "getTemplate").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: sampleTemplate,
      timestamp: "2026-12-16T00:00:00Z",
    });
    const submitSpy = vi.spyOn(selfAssessmentApi, "submit").mockResolvedValue({
      success: true,
      statusCode: 201,
      message: "Gửi bản tự đánh giá thành công",
      data: {
        id: "33333333-3333-3333-3333-333333333333",
        templateId: sampleTemplate.templateId,
        templateName: sampleTemplate.name,
        submittedAt: "2026-12-16T09:00:00Z",
        nextAllowedAt: "2026-12-23T09:00:00Z",
        scores: [],
      },
      timestamp: "2026-12-16T09:00:00Z",
    });

    renderWithProviders(<SelfAssessmentPage />);

    await waitFor(() => {
      expect(screen.getByText("Java")).toBeInTheDocument();
    });

    const javaSlider = screen.getByLabelText("Điểm tự đánh giá Java");
    const javaNote = screen.getByLabelText("Ghi chú Java");
    fireEvent.change(javaSlider, { target: { value: "84" } });
    fireEvent.change(javaNote, { target: { value: "Làm tốt Spring & OOP" } });

    fireEvent.click(screen.getByRole("button", { name: /Gửi tự đánh giá/i }));

    await waitFor(() => {
      expect(submitSpy).toHaveBeenCalledWith({
        templateId: sampleTemplate.templateId,
        scores: [
          {
            skillId: "22222222-2222-2222-2222-222222222201",
            score: 84,
            note: "Làm tốt Spring & OOP",
          },
        ],
      });
    });

    expect(mockNavigate).toHaveBeenCalledWith("/profile/skill-comparison");
  });

  it("blocks submit and shows validation error when no skills have been scored", async () => {
    vi.spyOn(selfAssessmentApi, "getTemplate").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: sampleTemplate,
      timestamp: "2026-12-16T00:00:00Z",
    });
    const submitSpy = vi.spyOn(selfAssessmentApi, "submit");

    renderWithProviders(<SelfAssessmentPage />);

    await waitFor(() => {
      expect(screen.getByText("Java")).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole("button", { name: /Gửi tự đánh giá/i }));

    expect(submitSpy).not.toHaveBeenCalled();
    expect(screen.getByRole("alert")).toHaveTextContent(
      "Vui lòng tự đánh giá ít nhất 1 kỹ năng trước khi gửi."
    );
  });

  it("displays 409 cooldown error banner and blocks navigation when submitted twice within 7 days", async () => {
    vi.spyOn(selfAssessmentApi, "getTemplate").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: sampleTemplate,
      timestamp: "2026-12-16T00:00:00Z",
    });

    const conflictError = new AxiosError(
      "Conflict",
      "ERR_BAD_REQUEST",
      undefined,
      undefined,
      {
        status: 409,
        statusText: "Conflict",
        headers: {},
        config: { headers: new AxiosHeaders() },
        data: {
          success: false,
          statusCode: 409,
          message:
            "Bạn chỉ được gửi tự đánh giá tối đa 1 lần mỗi 7 ngày. Vui lòng thử lại sau 23/12/2026 16:00",
          data: null,
          timestamp: "2026-12-16T09:00:00Z",
        },
      }
    );

    vi.spyOn(selfAssessmentApi, "submit").mockRejectedValue(conflictError);

    renderWithProviders(<SelfAssessmentPage />);

    await waitFor(() => {
      expect(screen.getByText("Java")).toBeInTheDocument();
    });

    fireEvent.change(screen.getByLabelText("Điểm tự đánh giá Java"), {
      target: { value: "75" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Gửi tự đánh giá/i }));

    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent(
        "Bạn chỉ được gửi tự đánh giá tối đa 1 lần mỗi 7 ngày"
      );
    });
    expect(mockNavigate).not.toHaveBeenCalled();
  });
});

describe("SkillComparisonPage (DG-02)", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockNavigate.mockReset();
  });

  it("renders comparison bars, exact self marker positions, directional labels, and hides bar when unmeasured", async () => {
    const items: SkillComparisonItem[] = [
      {
        skillId: "sk-over",
        skillName: "Java",
        measured: 60,
        self: 85,
        gap: 25,
        flag: "OVER",
        note: "Tự tin OOP",
      },
      {
        skillId: "sk-under",
        skillName: "React",
        measured: 80,
        self: 55,
        gap: -25,
        flag: "UNDER",
        note: null,
      },
      {
        skillId: "sk-match",
        skillName: "Git",
        measured: 70,
        self: 85,
        gap: 15,
        flag: "MATCH",
        note: null,
      },
      {
        skillId: "sk-nodata",
        skillName: "SQL",
        measured: null,
        self: 72,
        gap: null,
        flag: "NO_DATA",
        note: "Chưa có bài kiểm tra",
      },
      {
        skillId: "sk-noself",
        skillName: "HTML/CSS",
        measured: 85,
        self: null,
        gap: null,
        flag: "NO_DATA",
        note: null,
      },
    ];

    vi.spyOn(selfAssessmentApi, "getComparison").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: items,
      timestamp: "2026-12-16T09:00:00Z",
    });

    renderWithProviders(<SkillComparisonPage />);

    await waitFor(() => {
      expect(screen.getByText("Java")).toBeInTheDocument();
    });

    // OVER / UNDER / MATCH labels
    expect(
      screen.getByText("Tự đánh giá cao hơn thực tế")
    ).toBeInTheDocument();
    expect(
      screen.getByText("Tự đánh giá thấp hơn thực tế")
    ).toBeInTheDocument();
    expect(screen.getByText("Đánh giá phù hợp thực tế")).toBeInTheDocument();

    // Vertical marker positioned at exact self-score percentage
    const javaMarker = screen.getByTestId("self-marker-sk-over");
    expect(javaMarker).toHaveStyle({ left: "85%" });
    const javaMeasuredBar = screen.getByTestId("measured-bar-sk-over");
    expect(javaMeasuredBar).toHaveStyle({ width: "60%" });

    // Unmeasured skill: NO bar rendered, note & self-score text shown
    expect(screen.queryByTestId("comparison-bar-sk-nodata")).toBeNull();
    expect(screen.queryByTestId("measured-bar-sk-nodata")).toBeNull();
    expect(screen.getByTestId("no-measured-note-sk-nodata")).toHaveTextContent(
      "Chưa có dữ liệu đo"
    );
    expect(screen.getByTestId("no-measured-note-sk-nodata")).toHaveTextContent(
      "Tự đánh giá: 72/100"
    );

    // Measured skill without self score shows "Chưa tự đánh giá" instead of "Chưa có dữ liệu đo"
    const noselfItem = screen.getByTestId("skill-comparison-item-sk-noself");
    expect(noselfItem).toHaveTextContent("Chưa tự đánh giá");
    expect(noselfItem).toHaveTextContent("Đo: 85");
  });
});
