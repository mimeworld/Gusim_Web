import { useEffect, useRef } from "react";
// 열려 있는 동안에만 렌더링합니다.
export default function ConfirmDialog({
  title,
  confirmLabel,
  isBusy,
  error,
  onConfirm,
  onClose,
  children,
}) {
  const ref = useRef(null);
  useEffect(() => {
    ref.current.showModal();
  }, []);
  return (
    <dialog
      ref={ref}
      aria-labelledby="confirm-title"
      onCancel={(event) => isBusy && event.preventDefault()}
      onClose={onClose}
      className="m-auto w-[calc(100%_-_40px)] max-w-md rounded-xl border border-slate-200 bg-white p-7 shadow-xl backdrop:bg-black/35"
    >
      <h2 id="confirm-title">{title}</h2>
      <div className="my-5 space-y-3 break-words text-sm leading-7">
        {children}
      </div>
      {error && (
        <p className="alert mb-5" role="alert">
          {error}
        </p>
      )}
      <div className="flex flex-wrap justify-end gap-2">
        <button
          type="button"
          className="secondary"
          disabled={isBusy}
          onClick={() => ref.current.close()}
        >
          취소
        </button>
        <button
          type="button"
          className="button bg-red-700 hover:bg-red-800"
          disabled={isBusy}
          onClick={onConfirm}
        >
          {isBusy ? "처리 중…" : confirmLabel}
        </button>
      </div>
    </dialog>
  );
}
