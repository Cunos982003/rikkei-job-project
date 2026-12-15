import { useQuery } from "@tanstack/react-query";
import { profileApi } from "@/api/endpoints/profile.api";
import type { Internship } from "@/api/types/evaluation";
import { candidateKeys } from "@/api/queryKeys";
import { useAuthStore } from "@/store/useAuthStore";

export function useInternships(userId?: string) {
    const currentUserId = useAuthStore((s) => s.user?.id);
    const targetUserId = userId || currentUserId;

    return useQuery({
        queryKey: candidateKeys.profile.internships(targetUserId),

        queryFn: async (): Promise<Internship[]> => {
            const response = targetUserId
                ? await profileApi.getUserInternships(targetUserId)
                : await profileApi.getMyInternships();

            if (!response.success) {
                throw new Error(
                    response.message || "Không thể tải dữ liệu thực tập"
                );
            }

            return response.data ?? [];
        },

        staleTime: 60_000,
        retry: 1,
    });
}
