import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "Attendly — Attendance workspace",
  description: "A simple workspace for employee attendance and approvals.",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="en">
      <body>{children}</body>
    </html>
  );
}
