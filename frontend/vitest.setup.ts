import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { cloneElement, isValidElement, type ReactElement, type ReactNode } from "react";
import { afterEach, vi } from "vitest";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals(); // a test's fetch stub never leaks into the next one
  vi.unstubAllEnvs();
});

// jsdom does no layout, so Recharts' ResponsiveContainer measures 0 x 0 and renders nothing. Hand the chart a fixed size
// instead, so the tests run the real chart code (axes, formatters, tooltips) rather than an empty box.
vi.mock("recharts", async (importOriginal) => {
  const actual = await importOriginal<typeof import("recharts")>();
  const ResponsiveContainer = ({ children, height }: { children?: ReactNode; height?: number | string }) =>
    isValidElement(children)
      ? cloneElement(children as ReactElement<{ width?: number; height?: number }>, {
          width: 800,
          height: typeof height === "number" ? height : 300,
        })
      : null;
  return { ...actual, ResponsiveContainer };
});
