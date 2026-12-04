import { useQuery } from '@tanstack/react-query';
import { api } from '@/api/client';

interface UnreadNotificationResponse {
    count: number;
    data: any[];
}

export function useUnreadNotifications() {
    return useQuery({
        queryKey: ['notifications-unread'],
        queryFn: async (): Promise<UnreadNotificationResponse> => {
            // Xóa /api/v1 và sửa lại đúng đường dẫn Backend (thường là /notifications/unread)
            const res = await api.get<UnreadNotificationResponse>('/notifications/unread');
            return res.data;
        },
        refetchInterval: 15000,
    });
}