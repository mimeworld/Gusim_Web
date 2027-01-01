import { ChevronLeft, ChevronRight, X } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { getExifRows } from "../services/photos";
const CONTROL_CLASS =
  "grid size-11 place-items-center rounded-full bg-black/60 text-white hover:bg-black focus-visible:outline-white";
// photos: [{ url, alt, exif }]. 열려 있는 동안에만 렌더링합니다.
export default function PhotoViewer({ photos, index, onIndexChange, onClose }) {
  const ref = useRef(null);
  const [failedUrl, setFailedUrl] = useState(null);
  const photo = photos[index],
    hasMultiple = photos.length > 1,
    rows = getExifRows(photo.exif);
  const move = (step) =>
    onIndexChange((index + step + photos.length) % photos.length);
  useEffect(() => {
    ref.current.showModal();
  }, []);
  useEffect(() => {
    if (!hasMultiple) return;
    const onKeyDown = (event) => {
      if (event.altKey || event.ctrlKey || event.metaKey) return;
      if (event.key === "ArrowLeft") move(-1);
      else if (event.key === "ArrowRight") move(1);
      else return;
      event.preventDefault();
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  });
  return (
    <dialog
      ref={ref}
      aria-label="사진 크게 보기"
      onClose={onClose}
      className="photo-viewer m-0 h-dvh max-h-none w-screen max-w-none overflow-hidden bg-slate-950 p-0 text-white"
    >
      <div className="flex h-full flex-col lg:flex-row">
        <div className="relative min-h-0 min-w-0 flex-1">
          <button
            type="button"
            className={`${CONTROL_CLASS} absolute right-3 top-3 z-10`}
            aria-label="닫기"
            onClick={() => ref.current.close()}
          >
            <X />
          </button>
          {failedUrl === photo.url ? (
            <p className="grid h-full place-items-center p-6 text-slate-300">
              사진을 불러오지 못했습니다.
            </p>
          ) : (
            <img
              key={photo.url}
              src={photo.url}
              alt={photo.alt}
              onError={() => setFailedUrl(photo.url)}
              className="size-full object-contain"
            />
          )}
          {hasMultiple && (
            <>
              <button
                type="button"
                className={`${CONTROL_CLASS} absolute left-3 top-1/2 -translate-y-1/2`}
                aria-label="이전 사진"
                onClick={() => move(-1)}
              >
                <ChevronLeft />
              </button>
              <button
                type="button"
                className={`${CONTROL_CLASS} absolute right-3 top-1/2 -translate-y-1/2`}
                aria-label="다음 사진"
                onClick={() => move(1)}
              >
                <ChevronRight />
              </button>
            </>
          )}
        </div>
        <aside className="max-h-[40%] shrink-0 overflow-y-auto border-t border-slate-800 bg-slate-900 p-5 lg:max-h-none lg:w-80 lg:border-l lg:border-t-0 lg:p-7">
          <div className="flex items-baseline justify-between gap-3">
            <h2 className="text-base lg:text-xl">촬영 정보</h2>
            {hasMultiple && (
              <p className="text-sm text-slate-300" aria-live="polite">
                <span className="sr-only">사진 </span>
                {index + 1} / {photos.length}
              </p>
            )}
          </div>
          {rows.length ? (
            <dl className="mt-4 grid grid-cols-2 gap-x-4 gap-y-3 text-sm lg:grid-cols-1 lg:gap-y-4">
              {rows.map(([label, value]) => (
                <div key={label} className="min-w-0">
                  <dt className="text-xs text-slate-400">{label}</dt>
                  <dd className="mt-1 break-words">{value}</dd>
                </div>
              ))}
            </dl>
          ) : (
            <p className="mt-4 text-sm text-slate-300">촬영 정보가 없습니다</p>
          )}
        </aside>
      </div>
    </dialog>
  );
}
