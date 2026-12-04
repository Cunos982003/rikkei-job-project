import { useState, useEffect, useCallback } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { useMutation, useQueryClient, useQuery } from '@tanstack/react-query';
import { Button } from '../../components/common/Button';
import { UserCircle, ChevronDown, Loader2, Save, CheckCircle2 } from 'lucide-react';
import { evaluationApi } from '../../api/endpoints/evaluation.api';
import type { UpdateEvaluationRequest } from '../../api/endpoints/evaluation.api';
import { api } from '../../api/client';

interface Candidate {
    userId: string;
    fullName: string;
    batchName?: string;
}

interface Criteria {
    id: string;
    name: string;
    description: string;
    weight: number;
}

export default function MentorEvaluationFormPage() {
    const { id: evaluationId } = useParams();
    const navigate = useNavigate();
    const queryClient = useQueryClient();

    // 1. Lấy danh sách ứng viên
    const { data: students = [], isLoading: isLoadingCandidates } = useQuery({
        queryKey: ['mentor-candidates'],
        queryFn: async () => {
            const res = await api.get<{ data: Candidate[] }>('/mentor/students');
            return res.data.data;
        }
    });

    // 2. Lấy danh sách tiêu chí (Đã bỏ isLoadingCriteria vì không dùng)
    const { data: criteria = [] } = useQuery({
        queryKey: ['evaluation-criteria'],
        queryFn: async () => {
            return [
                { id: "22222222-2222-2222-2222-222222222221", name: "Java Core", description: "Hiểu sâu về OOP", weight: 1.0 },
                { id: "22222222-2222-2222-2222-222222222222", name: "Spring Boot", description: "Xây dựng REST API", weight: 1.2 },
                { id: "22222222-2222-2222-2222-222222222223", name: "SQL", description: "Viết truy vấn, tối ưu index", weight: 1.0 }
            ] as Criteria[];
        }
    });

    const [scores, setScores] = useState<Record<string, number>>({});
    const [comments, setComments] = useState<Record<string, string>>({});
    const [overallComment, setOverallComment] = useState("");
    const [isDirty, setIsDirty] = useState(false);
    const [lastSavedTime, setLastSavedTime] = useState<string | null>(null);
    const [selectedCandidateId, setSelectedCandidateId] = useState<string>("");

    useEffect(() => {
        if (students.length > 0 && !selectedCandidateId) {
            setSelectedCandidateId(students[0].userId);
        }
    }, [students, selectedCandidateId]);

    const currentCandidate = students.find(s => s.userId === selectedCandidateId);

    const saveDraftMutation = useMutation({
        mutationFn: async (payload: UpdateEvaluationRequest) => {
            if (evaluationId && evaluationId !== 'create') {
                return evaluationApi.updateEvaluation(evaluationId, payload);
            } else {
                return evaluationApi.createEvaluation({
                    templateId: "11111111-1111-1111-1111-111111111111",
                    userId: selectedCandidateId,
                    context: 'INTERNSHIP',
                    overallComment: payload.overallComment,
                    scores: payload.scores,
                });
            }
        },
        onSuccess: (data) => {
            const now = new Date();
            setLastSavedTime(`${now.getHours().toString().padStart(2, '0')}:${now.getMinutes().toString().padStart(2, '0')}`);
            setIsDirty(false);
            if (!evaluationId || evaluationId === 'create') {
                navigate(`/mentor/evaluations/${data.id}`, { replace: true });
            }
        },
        onError: (error: any) => {
            alert("Lỗi khi lưu nháp: " + (error.response?.data?.message || error.message));
        }
    });

    const submitMutation = useMutation({
        mutationFn: () => evaluationApi.submitEvaluation(evaluationId!),
        onSuccess: () => {
            queryClient.invalidateQueries({ queryKey: ['profile-evaluations'] });
            queryClient.invalidateQueries({ queryKey: ['notifications-unread'] });
            alert("Gửi phiếu đánh giá thành công!");
            navigate('/mentor/evaluations');
        },
        onError: (error: any) => {
            alert("Không thể gửi phiếu: " + (error.response?.data?.message || error.message));
        }
    });


    const handleSaveDraft = useCallback(() => {
        if (!isDirty || !selectedCandidateId) return;

        const payload: UpdateEvaluationRequest = {
            overallComment,
            scores: Object.keys(scores).map((criteriaId) => ({
                criterionId: criteriaId,
                score: scores[criteriaId],
                comment: comments[criteriaId] || "",
            }))
        };

        saveDraftMutation.mutate(payload);
    }, [isDirty, overallComment, scores, comments, saveDraftMutation, selectedCandidateId]);

    useEffect(() => {
        const interval = setInterval(handleSaveDraft, 30000);
        return () => clearInterval(interval);
    }, [handleSaveDraft]);

    useEffect(() => {
        const handleBeforeUnload = (e: BeforeUnloadEvent) => {
            if (isDirty) {
                e.preventDefault();
                e.returnValue = '';
            }
        };
        window.addEventListener('beforeunload', handleBeforeUnload);
        return () => window.removeEventListener('beforeunload', handleBeforeUnload);
    }, [isDirty]);

    const updateScore = (skillId: string, val: number) => {
        setScores(prev => ({ ...prev, [skillId]: val }));
        setIsDirty(true);
    };
    const updateComment = (skillId: string, val: string) => {
        setComments(prev => ({ ...prev, [skillId]: val }));
        setIsDirty(true);
    };

    const handleSubmit = () => {
        if (!selectedCandidateId) {
            alert("Vui lòng chọn ứng viên trước khi gửi!");
            return;
        }
        if (window.confirm("Gửi phiếu xong sẽ KHÔNG THỂ SỬA. Bạn có chắc chắn muốn gửi?")) {
            const payload: UpdateEvaluationRequest = {
                overallComment,
                scores: Object.keys(scores).map((criteriaId) => ({
                    criterionId: criteriaId,
                    score: scores[criteriaId],
                    comment: comments[criteriaId] || "",
                }))
            };

            saveDraftMutation.mutate(payload, {
                onSuccess: () => {
                    if (evaluationId && evaluationId !== 'create') {
                        submitMutation.mutate();
                    } else {
                        alert("Đã lưu nháp thành công. Vui lòng bấm Gửi lại để hoàn tất.");
                    }
                }
            });
        }
    };

    if (isLoadingCandidates) return <div className="p-8 text-center"><Loader2 className="w-8 h-8 animate-spin mx-auto text-blue-500" /></div>;

    return (
        <div className="container mx-auto py-8 px-4 max-w-3xl space-y-6">
            <div className="flex justify-between items-end">
                <div>
                    <h1 className="text-2xl font-bold">Nhập phiếu đánh giá</h1>
                    <p className="text-muted-foreground text-sm mt-1">
                        Ứng viên: <span className="font-semibold text-black">{currentCandidate?.fullName || "Chưa chọn"}</span>
                    </p>
                </div>
                <div className="text-sm font-medium text-gray-500">
                    {saveDraftMutation.isPending ? "Đang lưu..." : lastSavedTime ? `Đã lưu lúc ${lastSavedTime}` : 'Chưa lưu'}
                </div>
            </div>

            <div className="bg-white p-4 rounded-xl border border-gray-200 shadow-sm flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4">
                <div className="flex items-center gap-3">
                    <div className="bg-red-50 p-2 rounded-lg">
                        <UserCircle className="w-5 h-5 text-red-600" />
                    </div>
                    <div>
                        <label className="text-sm font-semibold text-gray-700 block">Chọn ứng viên để đánh giá</label>
                        <p className="text-xs text-gray-500">Danh sách thực tập sinh bạn quản lý</p>
                    </div>
                </div>

                <div className="relative w-full sm:w-72">
                    <select
                        value={selectedCandidateId}
                        onChange={(e) => setSelectedCandidateId(e.target.value)}
                        className="w-full appearance-none bg-gray-50 border border-gray-300 text-gray-900 text-sm rounded-lg focus:ring-red-500 focus:border-red-500 block p-2.5 pr-8 font-medium cursor-pointer"
                    >
                        {students.map(student => (
                            <option key={student.userId} value={student.userId}>
                                {student.fullName} {student.batchName ? `- ${student.batchName}` : ''}
                            </option>
                        ))}
                    </select>
                    <div className="pointer-events-none absolute inset-y-0 right-0 flex items-center px-2 text-gray-500">
                        <ChevronDown className="w-4 h-4" />
                    </div>
                </div>
            </div>

            <div className="space-y-8">
                {criteria.map((skill) => (
                    <div key={skill.id} className="space-y-3">
                        <div className="flex justify-between items-center">
                            <div>
                                <span className="font-semibold text-lg">{skill.name}</span>
                                <p className="text-sm text-gray-500">{skill.description}</p>
                            </div>
                            <span className="font-bold text-blue-600 text-xl">{scores[skill.id] ?? 0}/100</span>
                        </div>
                        <input
                            type="range" min="0" max="100" step="1"
                            value={scores[skill.id] ?? 0}
                            onChange={(e) => updateScore(skill.id, parseInt(e.target.value))}
                            className="w-full accent-blue-600 cursor-pointer"
                        />
                        <input
                            type="text" placeholder="Nhận xét cho tiêu chí này..."
                            className="w-full p-2 border rounded-md text-sm focus:outline-blue-500"
                            value={comments[skill.id] ?? ''}
                            onChange={(e) => updateComment(skill.id, e.target.value)}
                            onBlur={handleSaveDraft}
                        />
                        <div className="h-px w-full bg-gray-200 mt-6" />
                    </div>
                ))}
            </div>

            <div className="space-y-2">
                <label className="font-semibold text-lg">Nhận xét chung</label>
                <textarea
                    className="w-full p-3 border rounded-md min-h-[100px] focus:outline-blue-500"
                    placeholder="Đánh giá tổng quan về thái độ, tiềm năng của ứng viên..."
                    value={overallComment}
                    onChange={(e) => { setOverallComment(e.target.value); setIsDirty(true); }}
                    onBlur={handleSaveDraft}
                />
            </div>

            <div className="flex justify-end gap-4 pt-4 border-t">
                <Button variant="outline" onClick={() => navigate(-1)}>Hủy</Button>
                <Button
                    variant="outline"
                    onClick={handleSaveDraft}
                    disabled={!isDirty || saveDraftMutation.isPending}
                >
                    {saveDraftMutation.isPending ? <Loader2 className="w-4 h-4 mr-2 animate-spin" /> : <Save className="w-4 h-4 mr-2" />}
                    Lưu nháp
                </Button>
                <Button
                    onClick={handleSubmit}
                    disabled={submitMutation.isPending || saveDraftMutation.isPending}
                    className="bg-green-600 hover:bg-green-700 text-white"
                >
                    {submitMutation.isPending ? "Đang gửi..." : <><CheckCircle2 className="w-4 h-4 mr-2" /> Gửi đánh giá</>}
                </Button>
            </div>
        </div>
    );
}