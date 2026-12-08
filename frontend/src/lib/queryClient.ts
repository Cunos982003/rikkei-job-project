import { QueryClient } from "@tanstack/react-query";

/**
 * Cấu hình toàn cục cho TanStack Query v5 theo chuẩn dự án Rikkei Jobs
 */
export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 1000 * 15, // 15 giây để dữ liệu luôn mới khi chuyển trang
      gcTime: 1000 * 60 * 15, // 15 phút (giữ trong cache trước khi garbage collect)
      retry: (failureCount, error: any) => {
        // Không retry cho các lỗi 4xx (400, 401, 403, 404, 422) vì dữ liệu/quyền không đổi
        const status = error?.response?.status || error?.statusCode;
        if (status && status >= 400 && status < 500) {
          return false;
        }
        return failureCount < 1;
      },
      refetchOnWindowFocus: true, // Tự refetch khi người dùng quay lại tab trình duyệt
      refetchOnReconnect: true, // Tự refetch khi có mạng trở lại
    },
    mutations: {
      retry: 0, // Không tự động retry với các hành động tạo/sửa/xóa để tránh gửi đúp
    },
  },
});

