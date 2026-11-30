import { redirect } from "next/navigation";

export const metadata = { title: "Hồ sơ cá nhân | Nhà xe Sài Gòn" };

export default function ProfilePage() {
  redirect("/login?next=/profile");
}
