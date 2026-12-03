import { useQuery } from '@tanstack/react-query';
import { api } from '@/api/client';

// Định nghĩa kiểu dữ liệu trả về
interface UnreadNotificationResponse {
    count: number;
    data: any[];
}

export function useUnreadNotifications() {
    return useQuery({
        queryKey: ['notifications-unread'],
        queryFn: async (): Promise<UnreadNotificationResponse> => {
            const res = await api.get<UnreadNotificationResponse>('/api/v1/notifications/unread');
            return res.data; // Lúc này res.data đã có kiểu UnreadNotificationResponse
        },
        refetchInterval: 15000,
    });
}