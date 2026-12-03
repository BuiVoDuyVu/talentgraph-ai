import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { expect, it, vi } from "vitest";
import { AppShell } from "./AppShell";

const css = readFileSync(resolve("src/styles/app.css"), "utf8");

function visit(route: string) {
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string) => {
      if (url === "/api/v1/health") return Response.json({ status: "UP" });
      if (url === "/api/v1/auth/sessions/refresh") return new Response(null, { status: 401 });
      if (url.startsWith("/api/v1/jobs?"))
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      return new Response(null, { status: 404 });
    }),
  );
  vi.stubGlobal("matchMedia", () => ({
    matches: false,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  }));
  return render(
    <MemoryRouter initialEntries={[route]}>
      <AppShell />
    </MemoryRouter>,
  );
}
it.each([
  ["/", "Job directory"],
  ["/jobs/fixture", "Job details"],
  ["/auth", "Account access"],
  ["/candidate", "Candidate workspace"],
  ["/recruiter", "Recruiter workspace"],
  ["/admin", "Admin workspace"],
  ["/missing", "Page not found"],
])("renders accessible foundation for %s", async (route, heading) => {
  const { container } = visit(route!);
  expect(screen.getByRole("heading", { level: 1, name: heading })).toBeVisible();
  expect(screen.getByRole("link", { name: "Skip to main content" })).toHaveAttribute("href", "#main-content");
  expect(screen.getByRole("main")).toHaveAttribute("id", "main-content");
  expect(screen.getByRole("complementary")).toHaveClass("side");
  expect(css).toMatch(/\.side\s*\{[^}]*bg-navy-sidebar/);
  expect(screen.getByRole("navigation", { name: "Workspace" })).toBeVisible();
  expect(screen.getByRole("banner")).toHaveTextContent("Synthetic data only");
  expect(container.querySelector('[class*="lucide-bell"], [aria-label*="notification" i]')).toBeNull();
  expect(await screen.findByText("Healthy (UP)")).toBeVisible();
});
it("handles native Escape cancellation and returns focus to the drawer trigger", async () => {
  visit("/");
  const trigger = screen.getByRole("button", { name: "Open navigation" });
  const dialog = document.querySelector("dialog")!;
  // jsdom lacks native dialog methods. Browser QA exercises the platform focus trap.
  dialog.showModal = () => {
    dialog.open = true;
  };
  dialog.close = () => {
    dialog.open = false;
    fireEvent(dialog, new Event("close"));
  };
  await userEvent.setup().click(trigger);
  expect(screen.getByRole("dialog")).toBeVisible();
  expect(trigger).toHaveAttribute("aria-expanded", "true");
  fireEvent(dialog, new Event("cancel", { cancelable: true }));
  expect(dialog.open).toBe(false);
  expect(trigger).toHaveFocus();
  expect(await screen.findByText("Healthy (UP)")).toBeVisible();
});
