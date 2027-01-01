// 지도 화면에서만 필요하므로 LeafletMap 컴포넌트가 동적으로 불러옵니다.
import L from "leaflet";
import "leaflet/dist/leaflet.css";
const KOREA_CENTER = [36.3, 127.8];
const KOREA_ZOOM = 7;
const PIN_SVG =
  '<svg viewBox="0 0 30 40" aria-hidden="true"><path d="M15 1C7.3 1 1 7.2 1 14.9 1 25.2 15 39 15 39s14-13.8 14-24.1C29 7.2 22.7 1 15 1Z"/><circle cx="15" cy="15" r="5"/></svg>';

export { L };
export function createMap(element) {
  const map = L.map(element, {
    zoomControl: false,
    // 페이지를 스크롤하다 지도가 확대되지 않도록 지도를 누른 뒤에만 휠 확대를 켭니다.
    scrollWheelZoom: false,
    worldCopyJump: true,
    minZoom: 3,
  }).setView(KOREA_CENTER, KOREA_ZOOM);
  map.on("focus", () => map.scrollWheelZoom.enable());
  map.on("blur", () => map.scrollWheelZoom.disable());
  map.attributionControl.setPrefix(
    '<a href="https://leafletjs.com" target="_blank" rel="noreferrer">Leaflet</a>',
  );
  L.control.zoom({ zoomInTitle: "확대", zoomOutTitle: "축소" }).addTo(map);
  L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", {
    maxZoom: 19,
    attribution:
      '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a> contributors',
  }).addTo(map);
  return map;
}
export function createPin(latlng, options) {
  return L.marker(latlng, {
    ...options,
    icon: L.divIcon({
      className: "map-pin",
      html: PIN_SVG,
      iconSize: [30, 40],
      iconAnchor: [15, 39],
      popupAnchor: [0, -36],
    }),
  });
}
