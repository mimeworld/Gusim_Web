import { useEffect, useRef, useState } from "react";
import LeafletMap from "./LeafletMap";
const roundCoordinate = (value) => Math.round(value * 1e6) / 1e6;
// position: { latitude, longitude } 또는 null
export default function LocationPicker({ position, onChange }) {
  const [kit, setKit] = useState(null);
  const onChangeRef = useRef(onChange);
  useEffect(() => {
    onChangeRef.current = onChange;
  });
  useEffect(() => {
    if (!kit) return;
    const { map } = kit;
    if (position) map.setView([position.latitude, position.longitude], 13);
    const pick = ({ latlng }) => {
      const { lat, lng } = latlng.wrap();
      onChangeRef.current({
        latitude: roundCoordinate(lat),
        longitude: roundCoordinate(lng),
      });
    };
    map.on("click", pick);
    return () => map.off("click", pick);
  }, [kit]);
  useEffect(() => {
    if (!kit || !position) return;
    const pin = kit
      .createPin([position.latitude, position.longitude], {
        interactive: false,
        keyboard: false,
      })
      .addTo(kit.map);
    return () => pin.remove();
  }, [kit, position?.latitude, position?.longitude]);
  return (
    <LeafletMap
      label="출사지 위치 선택 지도"
      className="map-picker h-80 sm:h-96"
      onReady={setKit}
    />
  );
}
