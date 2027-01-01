// 날짜만 있는 값이라 Date로 바꾸면 시간대에 따라 하루가 밀릴 수 있어 그대로 나눕니다.
export const formatDate = (date) => date.split("-").join(". ") + ".";
