import { List, Map as MapIcon, Plus } from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import { PageTitle } from "../components";
import ActivityForm from "../components/ActivityForm";
import ActivityMap from "../components/ActivityMap";
import ConfirmDialog from "../components/ConfirmDialog";
import { useApp } from "../context";
import { formatDate } from "../services/activities";
import { api } from "../services/community";
const ALL_GENERATIONS = "ALL";
const VIEWS = [
  ["map", "지도로 보기", MapIcon],
  ["list", "목록으로 보기", List],
];
export default function Activities() {
  const { profile } = useApp();
  const isAdmin = profile?.role === "ADMIN";
  const [activities, setActivities] = useState(null),
    [view, setView] = useState("map"),
    [selectedGeneration, setSelectedGeneration] = useState(ALL_GENERATIONS),
    [error, setError] = useState(""),
    [message, setMessage] = useState(""),
    // { activity }: activity가 null이면 추가, 있으면 수정
    [editing, setEditing] = useState(null),
    [deleting, setDeleting] = useState(null),
    [deleteError, setDeleteError] = useState(""),
    [isBusy, setIsBusy] = useState(false);
  async function refresh() {
    setError("");
    try {
      setActivities(await api("/activities", { silent: true }));
    } catch (e) {
      setError(e.message);
    }
  }
  useEffect(() => {
    refresh();
  }, []);
  const generations = useMemo(
    () =>
      [...new Set(activities?.map((activity) => activity.generation))].sort(
        (a, b) => b - a,
      ),
    [activities],
  );
  // 선택한 기수의 마지막 활동이 삭제되면 전체 보기로 돌아갑니다.
  const generation = generations.includes(selectedGeneration)
    ? selectedGeneration
    : ALL_GENERATIONS;
  const visible = useMemo(
    () =>
      (activities || []).filter(
        (activity) =>
          generation === ALL_GENERATIONS || activity.generation === generation,
      ),
    [activities, generation],
  );
  function startEditing(activity) {
    setMessage("");
    setEditing({ activity });
  }
  async function handleSaved(saved) {
    setMessage(
      editing.activity ? "활동을 수정했습니다." : "활동을 추가했습니다.",
    );
    // 저장한 활동이 기수 필터에 가려지지 않게 합니다.
    if (generation !== saved.generation) setSelectedGeneration(ALL_GENERATIONS);
    setEditing(null);
    await refresh();
  }
  async function remove() {
    setIsBusy(true);
    setDeleteError("");
    try {
      await api(`/admin/activities/${deleting.id}`, {
        method: "DELETE",
        silent: true,
      });
      setDeleting(null);
      setMessage("활동을 삭제했습니다.");
      await refresh();
    } catch (e) {
      setDeleteError(e.message);
      if (e.status === 404) await refresh();
    } finally {
      setIsBusy(false);
    }
  }
  return (
    <>
      <PageTitle eyebrow="OUR ARCHIVE" title="동아리 활동 내역">
        <p>기수별로 쌓아가는 구도와 심도의 기록입니다.</p>
      </PageTitle>
      <main className="shell archive space-y-6">
        {message && (
          <p role="status" className="notice">
            {message}
          </p>
        )}
        {error && (
          <div role="alert" className="alert">
            활동 기록을 불러오지 못했습니다. {error}{" "}
            <button type="button" className="underline" onClick={refresh}>
              다시 시도
            </button>
          </div>
        )}
        {isAdmin && editing ? (
          <ActivityForm
            activity={editing.activity}
            onSaved={handleSaved}
            onCancel={() => setEditing(null)}
          />
        ) : (
          <>
            <div className="flex flex-wrap items-end justify-between gap-4">
              <div className="flex gap-2" role="group" aria-label="보기 방식">
                {VIEWS.map(([id, label, Icon]) => (
                  <button
                    key={id}
                    type="button"
                    aria-pressed={view === id}
                    className={view === id ? "button" : "secondary"}
                    onClick={() => setView(id)}
                  >
                    <Icon size={16} />
                    {label}
                  </button>
                ))}
              </div>
              <div className="flex items-end gap-3">
                <label>
                  기수
                  <select
                    className="min-w-28"
                    value={generation}
                    onChange={(e) =>
                      setSelectedGeneration(
                        e.target.value === ALL_GENERATIONS
                          ? ALL_GENERATIONS
                          : Number(e.target.value),
                      )
                    }
                  >
                    <option value={ALL_GENERATIONS}>전체</option>
                    {generations.map((value) => (
                      <option key={value} value={value}>
                        {value}기
                      </option>
                    ))}
                  </select>
                </label>
                {isAdmin && (
                  <button
                    type="button"
                    className="secondary"
                    onClick={() => startEditing(null)}
                  >
                    <Plus size={16} />
                    활동 추가
                  </button>
                )}
              </div>
            </div>
            {!activities && !error && <p>불러오는 중…</p>}
            {activities && view === "map" && (
              <>
                <ActivityMap activities={visible} />
                {!visible.length && (
                  <p className="text-center text-sm text-slate-500">
                    아직 등록된 활동이 없습니다.
                  </p>
                )}
                {isAdmin && visible.length > 0 && (
                  <p className="text-sm text-slate-500">
                    활동 수정과 삭제는 목록으로 보기에서 할 수 있습니다.
                  </p>
                )}
              </>
            )}
            {activities &&
              view === "list" &&
              (visible.length ? (
                <ul className="space-y-3">
                  {visible.map((activity) => (
                    <li
                      key={activity.id}
                      className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 p-4"
                    >
                      <div className="min-w-0">
                        <h2 className="break-words text-base">
                          {activity.place}
                        </h2>
                        <p className="mt-1 text-sm text-slate-500">
                          {activity.generation}기 ·{" "}
                          <time dateTime={activity.date}>
                            {formatDate(activity.date)}
                          </time>
                        </p>
                      </div>
                      {isAdmin && (
                        <div className="flex gap-2">
                          <button
                            type="button"
                            className="secondary"
                            aria-label={`${activity.place} 수정`}
                            onClick={() => startEditing(activity)}
                          >
                            수정
                          </button>
                          <button
                            type="button"
                            className="secondary text-red-700"
                            aria-label={`${activity.place} 삭제`}
                            onClick={() => {
                              setMessage("");
                              setDeleteError("");
                              setDeleting(activity);
                            }}
                          >
                            삭제
                          </button>
                        </div>
                      )}
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="empty">아직 등록된 활동이 없습니다.</p>
              ))}
          </>
        )}
      </main>
      {deleting && (
        <ConfirmDialog
          title="활동 삭제"
          confirmLabel="삭제"
          isBusy={isBusy}
          error={deleteError}
          onConfirm={remove}
          onClose={() => setDeleting(null)}
        >
          <p>
            <strong>{deleting.place}</strong> ({deleting.generation}기,{" "}
            {formatDate(deleting.date)}) 활동을 삭제할까요? 삭제한 활동은 복구할
            수 없습니다.
          </p>
        </ConfirmDialog>
      )}
    </>
  );
}
