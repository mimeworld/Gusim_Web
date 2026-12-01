export const BOARD_CATEGORIES = {
  CHAT: "잡담",
  QUESTION: "질문",
  INFO: "정보",
};
export function attachmentError(category, files, required = true) {
  if (required && category !== "BOARD" && !files.length)
    return "사진을 첨부해주세요.";
  if (files.reduce((total, file) => total + file.size, 0) > 100 * 1024 * 1024)
    return "첨부 사진의 합계는 100MB 이하여야 합니다.";
  return "";
}
