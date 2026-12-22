import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { TopCVTemplate } from "../TopCVTemplate";

describe("TopCVTemplate", () => {
  it("renders BADGES section with badge name, date, and description", () => {
    render(
      <TopCVTemplate
        title="CV Kiểm thử"
        targetPosition="Frontend Developer"
        header={{ fullName: "Nguyễn Văn A", email: "a@rikkei.vn" }}
        sections={[
          {
            sectionType: "BADGES",
            included: true,
            sortOrder: 1,
            data: [
              {
                id: "badge-1",
                code: "IOC_COMPLETED",
                name: "Hoàn thành IOC",
                icon: "🚀",
                description: "Hoàn thành kỳ thực tập IOC với điểm tổng kết >= 7.0",
                grantedAt: "20/12/2026",
              },
            ],
          },
        ]}
      />
    );

    expect(screen.getByText("Huy hiệu")).toBeInTheDocument();
    expect(screen.getByText("20/12/2026")).toBeInTheDocument();
    expect(screen.getByText("Hoàn thành IOC")).toBeInTheDocument();
    expect(
      screen.getByText("Hoàn thành kỳ thực tập IOC với điểm tổng kết >= 7.0")
    ).toBeInTheDocument();
  });
});
