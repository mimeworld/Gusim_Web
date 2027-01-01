import { Download, Trash2 } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import ConfirmDialog from "../../components/ConfirmDialog";
import PhotoViewer from "../../components/PhotoViewer";
import { api } from "../../services/community";
import { formatBytes } from "../../services/photos";
const USAGES = {
  PHOTO: "사진들",
  CRITIQUE: "크리틱",
  BOARD: "게시판",
  AVATAR: "프로필 사진",
  OFFICER: "임원진 소개",
};
const PAGE_SIZE = 40;
const INITIAL_QUERY = {
  page: 0,
  uploaderId: "",
  usage: "ALL",
  sort: "NEWEST",
  q: "",
};
const formatCount = (value) => `${(value ?? 0).toLocaleString("ko-KR")}장`;
const getPhotoName = (photo) => photo.originalName || `사진 #${photo.id}`;

function Summary({ summary }) {
  const { diskTotalBytes: total, diskFreeBytes: free } = summary;
  const used =
    total > 0 && free != null
      ? Math.min(100, Math.max(0, Math.round((1 - free / total) * 100)))
      : null;
  return (
    <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
      {[
        [
          "전체 사진",
          formatBytes(summary.totalStoredBytes),
          formatCount(summary.totalCount),
        ],
        [
          "미사용 사진",
          formatBytes(summary.unusedBytes),
          formatCount(summary.unusedCount),
        ],
        [
          "디스크 남은 용량",
          formatBytes(free),
          `전체 ${formatBytes(total)}${used === null ? "" : ` · ${used}% 사용 중`}`,
        ],
      ].map(([label, value, detail]) => (
        <div key={label} className="rounded-xl border border-slate-200 p-5">
          <p className="text-sm text-slate-500">{label}</p>
          <p className="mt-1 text-2xl font-semibold">{value}</p>
          <p className="mt-1 text-sm text-slate-500">{detail}</p>
        </div>
      ))}
    </div>
  );
}

function UploaderUsage({ uploaders }) {
  if (!uploaders.length) return null;
  return (
    <details className="rounded-xl border border-slate-200 p-5">
      <summary className="cursor-pointer text-sm font-semibold">
        회원별 사용량
      </summary>
      <div className="mt-4 max-h-80 overflow-y-auto">
        <table className="w-full text-left text-sm">
          <thead className="text-xs text-slate-500">
            <tr>
              <th className="py-2 font-medium">회원</th>
              <th className="py-2 text-right font-medium">장수</th>
              <th className="py-2 pr-3 text-right font-medium">저장 용량</th>
            </tr>
          </thead>
          <tbody>
            {uploaders.map((uploader, index) => (
              <tr
                key={uploader.memberId ?? `unknown-${index}`}
                className="border-t border-slate-100"
              >
                <td className="break-all py-2">
                  {uploader.name || "알 수 없음"}
                </td>
                <td className="py-2 text-right">
                  {formatCount(uploader.count)}
                </td>
                <td className="py-2 pr-3 text-right">
                  {formatBytes(uploader.bytes)}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </details>
  );
}

function PhotoRow({ photo, isBusy, onView, onDelete }) {
  const usages = photo.usages || [],
    isInUse = usages.length > 0,
    name = getPhotoName(photo),
    reasonId = `photo-${photo.id}-reason`;
  return (
    <li className="flex flex-col gap-4 rounded-xl border border-slate-200 p-4 sm:flex-row">
      <button
        type="button"
        className="shrink-0 cursor-zoom-in self-start"
        aria-haspopup="dialog"
        aria-label={`${name} 크게 보기`}
        onClick={onView}
      >
        <img
          src={photo.url}
          alt=""
          loading="lazy"
          className="size-28 rounded-lg bg-slate-50 object-cover"
        />
      </button>
      <div className="min-w-0 flex-1 space-y-1 text-sm">
        <h3 className="break-all font-semibold">{name}</h3>
        <p className="text-slate-500">
          {photo.uploaderName || "올린 회원 알 수 없음"} ·{" "}
          {photo.createdAt
            ? new Date(photo.createdAt).toLocaleString("ko-KR")
            : "올린 날짜 알 수 없음"}
        </p>
        <p className="text-slate-500">
          저장 크기 {formatBytes(photo.storedSize)}
          {photo.width && photo.height
            ? ` · ${photo.width}×${photo.height}`
            : ""}
        </p>
        {isInUse ? (
          <ul aria-label="사용처">
            {usages.map((usage, index) => (
              <li key={index} className="break-words">
                <span className="text-slate-500">
                  {USAGES[usage.type] || usage.type}
                </span>{" "}
                {usage.postId != null ? (
                  <Link
                    to={`/posts/${usage.postId}`}
                    className="font-medium text-club-700 underline"
                  >
                    {usage.title || "제목 없는 글"}
                  </Link>
                ) : (
                  usage.title
                )}
              </li>
            ))}
          </ul>
        ) : (
          <p className="text-amber-700">미사용</p>
        )}
      </div>
      <div className="flex shrink-0 flex-col gap-2 sm:items-end">
        <div className="flex gap-2">
          <a
            className="secondary"
            href={`/api/admin/photos/${photo.id}/download`}
            download
            aria-label={`${name} 다운로드`}
          >
            <Download size={16} />
            다운로드
          </a>
          <button
            type="button"
            className={`secondary text-red-700 ${isInUse ? "disabled:cursor-not-allowed" : ""}`}
            disabled={isInUse || isBusy}
            aria-label={`${name} 삭제`}
            aria-describedby={isInUse ? reasonId : undefined}
            onClick={onDelete}
          >
            <Trash2 size={16} />
            삭제
          </button>
        </div>
        {isInUse && (
          <p id={reasonId} className="text-xs text-slate-500">
            사용 중인 사진은 삭제할 수 없습니다.
          </p>
        )}
      </div>
    </li>
  );
}

export default function PhotosPanel() {
  const [query, setQuery] = useState(INITIAL_QUERY),
    [search, setSearch] = useState(""),
    [version, setVersion] = useState(0),
    [result, setResult] = useState(null),
    [summary, setSummary] = useState(null),
    [isLoading, setIsLoading] = useState(true),
    [listError, setListError] = useState(""),
    [summaryError, setSummaryError] = useState(""),
    [message, setMessage] = useState(""),
    [viewing, setViewing] = useState(null),
    // { type: "delete", photo } 또는 { type: "cleanup" }
    [confirm, setConfirm] = useState(null),
    [confirmError, setConfirmError] = useState(""),
    [isBusy, setIsBusy] = useState(false);
  const listTitle = useRef(null);
  const refresh = () => setVersion((value) => value + 1);
  function goToPage(page) {
    setQuery((current) => ({ ...current, page }));
    listTitle.current.scrollIntoView();
  }

  useEffect(() => {
    let isActive = true;
    setSummaryError("");
    api("/admin/photos/summary", { silent: true })
      .then((data) => isActive && setSummary(data))
      .catch((e) => isActive && setSummaryError(e.message));
    return () => {
      isActive = false;
    };
  }, [version]);

  useEffect(() => {
    let isActive = true;
    setIsLoading(true);
    setListError("");
    const params = new URLSearchParams({
      page: query.page,
      size: PAGE_SIZE,
      usage: query.usage,
      sort: query.sort,
    });
    if (query.uploaderId) params.set("uploaderId", query.uploaderId);
    if (query.q) params.set("q", query.q);
    api(`/admin/photos?${params}`, { silent: true })
      .then((data) => {
        if (!isActive) return;
        // 삭제로 마지막 페이지가 없어졌으면 남아 있는 마지막 페이지로 이동합니다.
        const lastPage = Math.max(0, data.totalPages - 1);
        if (query.page > lastPage) {
          setQuery((current) => ({ ...current, page: lastPage }));
          return;
        }
        setResult(data);
        setIsLoading(false);
      })
      .catch((e) => {
        if (!isActive) return;
        setResult(null);
        setListError(e.message);
        setIsLoading(false);
      });
    return () => {
      isActive = false;
    };
  }, [query, version]);

  const filter = (changes) =>
    setQuery((current) => ({ ...current, ...changes, page: 0 }));
  function openConfirm(next) {
    setMessage("");
    setConfirmError("");
    setConfirm(next);
  }
  async function runConfirmed() {
    setIsBusy(true);
    setConfirmError("");
    try {
      if (confirm.type === "delete") {
        await api(`/admin/photos/${confirm.photo.id}`, {
          method: "DELETE",
          silent: true,
        });
        setMessage(`${getPhotoName(confirm.photo)} 사진을 삭제했습니다.`);
      } else {
        const { deletedCount, freedBytes } = await api(
          "/admin/photos/cleanup",
          { method: "POST", silent: true },
        );
        setMessage(
          deletedCount
            ? `미사용 사진 ${formatCount(deletedCount)}을 삭제해 ${formatBytes(freedBytes)}를 확보했습니다. 올린 지 24시간이 지나지 않은 사진은 남아 있을 수 있습니다.`
            : "정리할 사진이 없습니다. 올린 지 24시간이 지나지 않은 미사용 사진은 삭제되지 않습니다.",
        );
      }
      setConfirm(null);
      refresh();
    } catch (e) {
      setConfirmError(
        e.status === 409
          ? "사용 중인 사진이라 삭제할 수 없습니다. 목록에서 사용처를 확인해주세요."
          : e.message,
      );
      // 그사이 사용처가 바뀌었거나 이미 삭제된 사진이면 목록을 최신으로 맞춥니다.
      if (e.status === 409 || e.status === 404) refresh();
    } finally {
      setIsBusy(false);
    }
  }

  const items = result?.items || [],
    uploaders = summary?.byUploader || [];
  return (
    <div className="space-y-6">
      {message && (
        <div className="notice sticky top-4 z-10 flex items-start justify-between gap-3 shadow-sm">
          <p role="status">{message}</p>
          <button
            type="button"
            className="shrink-0 underline"
            onClick={() => setMessage("")}
          >
            닫기
          </button>
        </div>
      )}
      <section className="space-y-4" aria-labelledby="photo-summary-title">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 id="photo-summary-title">저장 용량</h2>
          <button
            type="button"
            className="secondary text-red-700"
            disabled={isBusy || !summary?.unusedCount}
            onClick={() => openConfirm({ type: "cleanup" })}
          >
            <Trash2 size={16} />
            미사용 사진 정리
          </button>
        </div>
        {summaryError && (
          <p role="alert" className="alert">
            용량 정보를 불러오지 못했습니다. {summaryError}
          </p>
        )}
        {summary ? (
          <>
            <Summary summary={summary} />
            <UploaderUsage uploaders={uploaders} />
          </>
        ) : (
          !summaryError && <p>불러오는 중…</p>
        )}
      </section>

      <section className="space-y-4" aria-labelledby="photo-list-title">
        <h2 id="photo-list-title" ref={listTitle}>
          사진 목록{" "}
          {result && (
            <span className="text-sm text-slate-500">
              {formatCount(result.totalItems)}
            </span>
          )}
        </h2>
        <div className="grid items-end gap-4 sm:grid-cols-3 lg:grid-cols-[1fr_1fr_1fr_2fr]">
          <label>
            사용처
            <select
              value={query.usage}
              onChange={(e) => filter({ usage: e.target.value })}
            >
              <option value="ALL">전체</option>
              {Object.entries(USAGES).map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
              <option value="UNUSED">미사용</option>
            </select>
          </label>
          <label>
            올린 회원
            <select
              value={query.uploaderId}
              onChange={(e) => filter({ uploaderId: e.target.value })}
            >
              <option value="">전체</option>
              {uploaders
                .filter((uploader) => uploader.memberId != null)
                .map((uploader) => (
                  <option key={uploader.memberId} value={uploader.memberId}>
                    {uploader.name || `회원 #${uploader.memberId}`}
                  </option>
                ))}
            </select>
          </label>
          <label>
            정렬
            <select
              value={query.sort}
              onChange={(e) => filter({ sort: e.target.value })}
            >
              <option value="NEWEST">최신순</option>
              <option value="LARGEST">용량순</option>
            </select>
          </label>
          <form
            role="search"
            className="flex items-end gap-2 sm:col-span-3 lg:col-span-1"
            onSubmit={(e) => {
              e.preventDefault();
              filter({ q: search.trim() });
            }}
          >
            <label className="min-w-0 flex-1">
              검색
              <input
                type="search"
                placeholder="원본 파일명 또는 회원 이름"
                value={search}
                onChange={(e) => {
                  setSearch(e.target.value);
                  if (!e.target.value && query.q) filter({ q: "" });
                }}
              />
            </label>
            <button className="secondary shrink-0">검색</button>
          </form>
        </div>
        {listError && (
          <div role="alert" className="alert">
            사진 목록을 불러오지 못했습니다. {listError}{" "}
            <button type="button" className="underline" onClick={refresh}>
              다시 시도
            </button>
          </div>
        )}
        {isLoading && !result && <p>불러오는 중…</p>}
        {result && (
          <div aria-busy={isLoading} className={isLoading ? "opacity-60" : ""}>
            {items.length ? (
              <ul className="space-y-3">
                {items.map((photo, index) => (
                  <PhotoRow
                    key={photo.id}
                    photo={photo}
                    isBusy={isBusy}
                    onView={() => setViewing({ items, index })}
                    onDelete={() => openConfirm({ type: "delete", photo })}
                  />
                ))}
              </ul>
            ) : (
              <p className="empty">조건에 맞는 사진이 없습니다.</p>
            )}
          </div>
        )}
        {result?.totalPages > 1 && (
          <nav
            aria-label="사진 목록 페이지"
            className="flex items-center justify-center gap-4"
          >
            <button
              type="button"
              className="secondary"
              disabled={isLoading || query.page === 0}
              onClick={() => goToPage(query.page - 1)}
            >
              이전
            </button>
            <span className="text-sm" aria-live="polite">
              {result.page + 1} / {result.totalPages}
            </span>
            <button
              type="button"
              className="secondary"
              disabled={isLoading || query.page >= result.totalPages - 1}
              onClick={() => goToPage(query.page + 1)}
            >
              다음
            </button>
          </nav>
        )}
      </section>

      {viewing && (
        <PhotoViewer
          photos={viewing.items.map((photo) => ({
            ...photo,
            alt: getPhotoName(photo),
          }))}
          index={viewing.index}
          onIndexChange={(index) => setViewing({ ...viewing, index })}
          onClose={() => setViewing(null)}
        />
      )}
      {confirm && (
        <ConfirmDialog
          title={confirm.type === "delete" ? "사진 삭제" : "미사용 사진 정리"}
          confirmLabel={confirm.type === "delete" ? "삭제" : "정리 실행"}
          isBusy={isBusy}
          error={confirmError}
          onConfirm={runConfirmed}
          onClose={() => setConfirm(null)}
        >
          {confirm.type === "delete" ? (
            <>
              <p>
                <strong className="break-all">
                  {getPhotoName(confirm.photo)}
                </strong>{" "}
                사진을 삭제할까요? 삭제한 사진은 되돌릴 수 없습니다.
              </p>
              <p className="text-slate-500">
                방금 올린 사진은 회원이 작성 중인 글에 쓰일 수 있습니다.
              </p>
            </>
          ) : (
            <>
              <p>
                어디에도 쓰이지 않는 사진을 모두 삭제합니다. 삭제한 사진은
                되돌릴 수 없습니다.
              </p>
              <p className="text-slate-500">
                올린 지 24시간이 지난 사진만 삭제되므로, 정리한 뒤에도 미사용
                사진이 남을 수 있습니다.
              </p>
            </>
          )}
        </ConfirmDialog>
      )}
    </div>
  );
}
