import { cn } from "../lib/utils";

export default function UserAvatar({ user, className }) {
  const initial = (user?.displayName || user?.githubUsername || "U")
    .charAt(0)
    .toUpperCase();

  if (user?.avatarUrl) {
    return (
      <img className={cn("shell-avatar", className)} src={user.avatarUrl} alt="" />
    );
  }

  return (
    <span className={cn("shell-avatar shell-avatar-fallback", className)}>
      {initial}
    </span>
  );
}