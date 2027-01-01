package club.gusim.domain;

/** A place that references a stored photo. postId is null for avatars and officer cards. */
public record PhotoUsage(String url, String type, Long postId, String title) {}
