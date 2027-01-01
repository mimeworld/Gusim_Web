import { useEffect, useState } from "react";
import { formatDate } from "../services/activities";
import LeafletMap from "./LeafletMap";
// 핀이 이 거리(px) 안에 겹치면 한 창에 함께 표시합니다.
const OVERLAP_DISTANCE = 18;
const MAX_POPUP_ITEMS = 5;

// 출사지 이름은 사용자 입력이므로 HTML 문자열 대신 textContent로 넣습니다.
function createPopupContent(activities) {
  const list = document.createElement("ul");
  const addItem = (className, ...lines) => {
    const item = document.createElement("li");
    item.className = className;
    lines.forEach(([tag, text]) => {
      const line = document.createElement(tag);
      line.textContent = text;
      item.append(line);
    });
    list.append(item);
  };
  activities
    .slice(0, MAX_POPUP_ITEMS)
    .forEach((activity) =>
      addItem(
        "map-popup-item",
        ["strong", activity.place],
        ["span", `${activity.generation}기 · ${formatDate(activity.date)}`],
      ),
    );
  if (activities.length > MAX_POPUP_ITEMS)
    addItem("map-popup-item", [
      "span",
      `외 ${activities.length - MAX_POPUP_ITEMS}건`,
    ]);
  return list;
}

export default function ActivityMap({ activities }) {
  const [kit, setKit] = useState(null);
  useEffect(() => {
    if (!kit) return;
    const { map, L, createPin } = kit;
    const popup = L.popup({
      closeButton: false,
      autoPan: false,
      offset: [0, -36],
      className: "map-popup",
    });
    const pins = activities.map((activity) => ({
      activity,
      marker: createPin([activity.latitude, activity.longitude]),
    }));
    const open = (marker) => {
      const point = map.latLngToLayerPoint(marker.getLatLng());
      const overlapped = pins.filter(
        (pin) =>
          point.distanceTo(map.latLngToLayerPoint(pin.marker.getLatLng())) <=
          OVERLAP_DISTANCE,
      );
      popup
        .setLatLng(marker.getLatLng())
        .setContent(createPopupContent(overlapped.map((pin) => pin.activity)))
        .openOn(map);
    };
    const close = () => map.closePopup(popup);
    const layer = L.layerGroup().addTo(map);
    pins.forEach(({ activity, marker }) => {
      marker
        .on("mouseover", () => open(marker))
        .on("mouseout", close)
        .on("click", ({ originalEvent }) => {
          open(marker);
          // 마우스로 누를 때 지도가 움직이면 커서가 핀에서 벗어나 창이 닫힙니다.
          if (originalEvent.pointerType === "mouse") return;
          popup.options.autoPan = true;
          popup.update();
          popup.options.autoPan = false;
        })
        .addTo(layer);
      const element = marker.getElement();
      element.setAttribute(
        "aria-label",
        `${activity.place}, ${activity.generation}기, ${formatDate(activity.date)}`,
      );
      element.addEventListener("focus", () => open(marker));
      element.addEventListener("blur", close);
    });
    if (pins.length)
      map.fitBounds(L.latLngBounds(pins.map((pin) => pin.marker.getLatLng())), {
        // 위쪽은 핀 위에 뜨는 창이 잘리지 않도록 넉넉히 비웁니다.
        paddingTopLeft: [50, 130],
        paddingBottomRight: [50, 30],
        maxZoom: 13,
        animate: false,
      });
    return () => {
      close();
      layer.remove();
    };
  }, [kit, activities]);
  return (
    <LeafletMap
      label="활동 지도"
      className="h-[65vh] min-h-96"
      onReady={setKit}
    />
  );
}
