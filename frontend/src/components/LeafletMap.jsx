import { useEffect, useRef, useState } from "react";
// 지도가 준비되면 onReady에 { map, L, createPin }을 전달합니다.
export default function LeafletMap({ label, className, onReady }) {
  const ref = useRef(null);
  const [hasError, setHasError] = useState(false);
  useEffect(() => {
    let isActive = true,
      map,
      observer;
    import("../services/leafletMap")
      .then(({ createMap, createPin, L }) => {
        if (!isActive) return;
        map = createMap(ref.current);
        observer = new ResizeObserver(() => map.invalidateSize());
        observer.observe(ref.current);
        onReady({ map, L, createPin });
      })
      .catch(() => isActive && setHasError(true));
    return () => {
      isActive = false;
      observer?.disconnect();
      map?.remove();
    };
  }, []);
  if (hasError)
    return (
      <p role="alert" className="alert">
        지도를 불러오지 못했습니다. 새로고침 후 다시 시도해주세요.
      </p>
    );
  return (
    <div
      ref={ref}
      role="region"
      aria-label={label}
      className={`isolate rounded-xl border border-slate-200 bg-slate-100 ${className}`}
    />
  );
}
