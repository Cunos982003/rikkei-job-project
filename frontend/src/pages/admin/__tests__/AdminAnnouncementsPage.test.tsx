import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { AdminAnnouncementsPage } from "../AdminAnnouncementsPage";
import { adminAnnouncementsApi } from "@/api/endpoints/admin-announcements.api";
import { api } from "@/api/client";

describe("AdminAnnouncementsPage history loading", () => {
  let queryClient: QueryClient;

  beforeEach(() => {
    queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
    queryClient.clear();
  });

  it("renders announcement history from backend PageResponse { items, pagination }", async () => {
    vi.spyOn(api, "get").mockImplementation(async (url: string) => {
      if (url === "/admin/announcements/preview-recipients") {
        return {
          success: true,
          statusCode: 200,
          message: "OK",
          timestamp: "",
          data: { totalRecipients: 12, byRole: { HR: 5, STAFF: 7 } },
        };
      }
      if (url === "/admin/announcements") {
        return {
          success: true,
          statusCode: 200,
          message: "OK",
          timestamp: "",
          data: {
            items: [
              {
                id: "ann-1",
                title: "Bảo trì hệ thống cuối tuần",
                content: "Hệ thống sẽ bảo trì lúc 23:00.",
                targetRoles: "HR,STAFF",
                createdBy: "admin-1",
                createdAt: "2026-12-22T10:00:00Z",
                recipientCount: 12,
                status: "SENT",
                sentAt: "2026-12-22T10:00:05Z",
              },
              {
                id: "ann-2",
                title: "Thông báo thử nghiệm lỗi",
                content: "Nội dung cần gửi lại.",
                targetRoles: "",
                createdBy: "admin-1",
                createdAt: "2026-12-22T11:00:00Z",
                recipientCount: 0,
                status: "FAILED",
                errorMessage: "auth-service timeout",
              },
            ],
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
        };
      }
      throw new Error(`Unexpected GET ${url}`);
    });

    const retrySpy = vi.spyOn(adminAnnouncementsApi, "retryAnnouncement").mockResolvedValue({
      id: "ann-2",
      title: "Thông báo thử nghiệm lỗi",
      content: "Nội dung cần gửi lại.",
      targetRoles: "",
      createdBy: "admin-1",
      createdAt: "2026-12-22T11:00:00Z",
      recipientCount: 0,
      status: "SENDING",
    });

    render(
      <QueryClientProvider client={queryClient}>
        <AdminAnnouncementsPage />
      </QueryClientProvider>
    );

    const historyTab = await screen.findByRole("tab", { name: /Lịch sử \(2\)/i });
    expect(historyTab).toBeInTheDocument();

    fireEvent.mouseDown(historyTab);
    fireEvent.click(historyTab);

    expect(await screen.findByText("Bảo trì hệ thống cuối tuần")).toBeInTheDocument();
    expect(screen.getByText("Thông báo thử nghiệm lỗi")).toBeInTheDocument();
    expect(screen.queryByText("Chưa có thông báo nào")).not.toBeInTheDocument();

    const retryButton = screen.getByRole("button", { name: /Gửi lại/i });
    fireEvent.click(retryButton);
    await waitFor(() => expect(retrySpy).toHaveBeenCalledWith("ann-2"));
  });

  it("normalizes legacy Spring Page { content, totalElements, totalPages } payloads", async () => {
    vi.spyOn(api, "get").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {
        content: [
          {
            id: "ann-legacy",
            title: "Thông báo cũ",
            content: "Nội dung cũ",
            targetRoles: "",
            createdBy: "admin-1",
            createdAt: "2026-12-20T08:00:00Z",
            recipientCount: 5,
            status: "SENT",
          },
        ],
        totalElements: 1,
        totalPages: 1,
        page: 0,
        size: 20,
        first: true,
        last: true,
      },
    });

    const page = await adminAnnouncementsApi.getAllAnnouncements(0, 20);
    expect(page.items).toHaveLength(1);
    expect(page.items[0].title).toBe("Thông báo cũ");
    expect(page.pagination.totalElements).toBe(1);
    expect(page.pagination.totalPages).toBe(1);
  });
});
