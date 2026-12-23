import { useQuery } from "@tanstack/react-query";
import { profileApi } from "@/api/endpoints/profile.api";
import type { Internship } from "@/api/types/evaluation";
import { candidateKeys } from "@/api/queryKeys";
import { useAuthStore } from "@/store/useAuthStore";

export function useInternships(
    userId?: string,
    options?: { enabled?: boolean; silentError?: boolean }
) {
    const currentUserId = useAuthStore((s) => s.user?.id);
    const targetUserId = userId || currentUserId;
    const enabled = options?.enabled ?? true;
    const silentError = options?.silentError ?? false;

    return useQuery({
        queryKey: candidateKeys.profile.internships(targetUserId),

        queryFn: async (): Promise<Internship[]> => {
            if (!targetUserId) {
                return [];
            }
            const response = await profileApi.getUserInternships(targetUserId, silentError);

            if (!response.success) {
                throw new Error(
                    response.message || "Không thể tải dữ liệu thực tập"
                );
            }

            return response.data ?? [];
        },

        enabled: enabled && Boolean(targetUserId),
        staleTime: 0,
        refetchOnMount: "always",
        retry: 1,
    });
}
