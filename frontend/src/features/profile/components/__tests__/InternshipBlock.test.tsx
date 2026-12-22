import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { InternshipBlock } from "../InternshipBlock";

function renderWithQueryClient(ui: React.ReactElement) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(<QueryClientProvider client={client}>{ui}</QueryClientProvider>);
}

describe("InternshipBlock & InternHeaderBanner status sync", () => {
  it("displays Đã hoàn thành when status is COMPLETED even if finalScore is null", () => {
    renderWithQueryClient(
      <InternshipBlock
        internName="Khổng Thị Hà"
        readOnly
        itemsOverride={[
          {
            id: "intern-1",
            batchName: "1212",
            topicName: "Thực tập sinh Backend",
            groupName: "Nhóm Công ty Cổ phần Rikkeisoft",
            jobTitle: "Thực tập sinh Backend",
            companyName: "Công ty Cổ phần Rikkeisoft",
            mentorEmail: "mentor1@rikkeijobs.test",
            finalScore: null,
            status: "COMPLETED",
            tasks: [],
          },
        ]}
      />
    );

    expect(screen.getByText("Đã hoàn thành")).toBeInTheDocument();
    expect(screen.queryByText("Đang thực tập")).not.toBeInTheDocument();
  });

  it("displays Đang thực tập when status is ACTIVE and finalScore is null", () => {
    renderWithQueryClient(
      <InternshipBlock
        internName="Khổng Thị Hà"
        readOnly
        itemsOverride={[
          {
            id: "intern-2",
            batchName: "1212",
            topicName: "Thực tập sinh Backend",
            groupName: "Nhóm Công ty Cổ phần Rikkeisoft",
            mentorEmail: "mentor1@rikkeijobs.test",
            finalScore: null,
            status: "ACTIVE",
            tasks: [],
          },
        ]}
      />
    );

    expect(screen.getByText("Đang thực tập")).toBeInTheDocument();
  });
});
