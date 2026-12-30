# Device check

What a run on a real device has to show, because neither the compile, the unit tests nor the engine harness can. Each
entry names the screen, the state that reaches it, and the one thing to look at. An entry leaves this file when a
device run has shown it.

- [ ] **Beam result - a section past the singly reinforced limit.** Design a beam whose demand is past the limit
      (250 x 500 at fcu 30, fy 420 reaches it at 375 kN.m), then open the result card and read the flexure row and the
      notes card below it. The flexure row must read "Singly reinforced limit" with the limit area, not "As required"
      with the demand. The warning must wrap inside the notes card and not clip: it carries both languages and is
      three times longer than the sentence it replaced, and while `NotesCard` -> `AppTextBlock(maxLines =
      Int.MAX_VALUE, fillMaxWidth())` should wrap it, that is inference until a device shows it.
