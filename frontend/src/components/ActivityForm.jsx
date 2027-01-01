import { useState } from "react";
import { api } from "../services/community";
import LocationPicker from "./LocationPicker";
// activity가 없으면 추가, 있으면 수정합니다.
export default function ActivityForm({ activity, onSaved, onCancel }) {
  const [form, setForm] = useState({
      generation: activity?.generation ?? "",
      date: activity?.date ?? "",
      place: activity?.place ?? "",
    }),
    [position, setPosition] = useState(
      activity
        ? { latitude: activity.latitude, longitude: activity.longitude }
        : null,
    ),
    [error, setError] = useState(""),
    [isBusy, setIsBusy] = useState(false);
  const field = (name) => ({
    value: form[name],
    onChange: (e) => setForm({ ...form, [name]: e.target.value }),
  });
  async function save(event) {
    event.preventDefault();
    const place = form.place.trim();
    if (!place) return setError("출사지 이름을 입력해주세요.");
    if (!position) return setError("지도를 눌러 출사지 위치를 지정해주세요.");
    setIsBusy(true);
    setError("");
    try {
      const saved = await api(
        activity ? `/admin/activities/${activity.id}` : "/admin/activities",
        {
          method: activity ? "PUT" : "POST",
          silent: true,
          body: JSON.stringify({
            generation: Number(form.generation),
            date: form.date,
            place,
            ...position,
          }),
        },
      );
      onSaved(saved);
    } catch (e) {
      setError(e.message);
      setIsBusy(false);
    }
  }
  return (
    <form className="panel space-y-5" onSubmit={save}>
      <h2>{activity ? "활동 수정" : "활동 추가"}</h2>
      <div className="grid gap-4 sm:grid-cols-[1fr_1fr_2fr]">
        <label>
          기수
          <input
            type="number"
            min="1"
            max="999"
            step="1"
            required
            {...field("generation")}
          />
        </label>
        <label>
          날짜
          <input type="date" required {...field("date")} />
        </label>
        <label>
          출사지 이름
          <input
            required
            maxLength={100}
            placeholder="예: 경복궁"
            {...field("place")}
          />
        </label>
      </div>
      <div className="space-y-2">
        <p className="text-sm font-medium text-slate-700">출사지 위치</p>
        <p className="text-sm text-slate-500" aria-live="polite">
          {position
            ? "위치를 지정했습니다. 다른 곳을 누르면 바뀝니다."
            : "지도를 눌러 위치를 지정해주세요."}
        </p>
        <LocationPicker
          position={position}
          onChange={(value) => {
            setPosition(value);
            setError("");
          }}
        />
      </div>
      {error && (
        <p role="alert" className="alert">
          {error}
        </p>
      )}
      <div className="flex gap-2">
        <button className="button" disabled={isBusy}>
          저장
        </button>
        <button
          type="button"
          className="secondary"
          disabled={isBusy}
          onClick={onCancel}
        >
          취소
        </button>
      </div>
    </form>
  );
}
