import { useState } from "react";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";

import { Dialog } from "./Dialog";

describe("Dialog", () => {
  it("labels the dialog, closes on Escape, and restores trigger focus", async () => {
    const user = userEvent.setup();
    render(<DialogHarness />);
    const trigger = screen.getByRole("button", { name: "Archive project" });

    await user.click(trigger);

    expect(screen.getByRole("dialog", { name: "Archive project" })).toBeVisible();
    expect(screen.getByText("Historical data remains readable.")).toBeVisible();
    await user.keyboard("{Escape}");
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();
  });
});

function DialogHarness() {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button type="button" onClick={() => setOpen(true)}>Archive project</button>
      <Dialog
        open={open}
        title="Archive project"
        description="Historical data remains readable."
        onClose={() => setOpen(false)}
      >
        <button type="button" onClick={() => setOpen(false)}>Cancel</button>
      </Dialog>
    </>
  );
}
