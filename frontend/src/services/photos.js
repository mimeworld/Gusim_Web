const isEmpty = (value) =>
  value === null || value === undefined || value === "";
const trimNumber = (value) => String(Math.round(Number(value) * 10) / 10);

// 카메라의 현지 시각이라 시간대가 없습니다. Date로 바꾸지 않고 그대로 표시합니다.
function formatTakenAt(value) {
  const match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}:\d{2}(?::\d{2})?)/.exec(value);
  return match ? `${match[1]}. ${match[2]}. ${match[3]}. ${match[4]}` : value;
}
// 모델명에 제조사가 이미 들어 있으면(예: Canon / Canon EOS R6) 한 번만 표시합니다.
function formatCamera(make, model) {
  if (isEmpty(make) || isEmpty(model)) return make || model;
  const brand = make.trim().split(/\s+/)[0].toLowerCase();
  return model.toLowerCase().startsWith(brand) ? model : `${make} ${model}`;
}
export function getExifRows(exif) {
  if (!exif) return [];
  const format = (value, formatter) =>
    isEmpty(value) ? null : formatter(value);
  return [
    ["촬영 일시", format(exif.takenAt, formatTakenAt)],
    ["카메라", formatCamera(exif.cameraMake, exif.cameraModel)],
    ["렌즈", exif.lensModel],
    ["초점거리", format(exif.focalLength, (v) => `${trimNumber(v)}mm`)],
    ["조리개", format(exif.aperture, (v) => `f/${trimNumber(v)}`)],
    ["셔터속도", format(exif.exposureTime, (v) => `${v}초`)],
    ["ISO", exif.iso],
  ].filter(([, value]) => !isEmpty(value));
}
export function formatBytes(bytes) {
  if (isEmpty(bytes)) return "알 수 없음";
  const units = ["B", "KB", "MB", "GB", "TB"];
  let value = Number(bytes),
    unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit += 1;
  }
  return `${unit ? value.toFixed(1) : value}${units[unit]}`;
}
