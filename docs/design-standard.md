# Design standard

The Android screens of COBIT are Material 3 in the colours of IBM's Carbon. The PC page is Carbon throughout. The same numbers hold in ARLU, ACAL, ARTO and COBIT. The rules for every app are the [UI and UX guidelines](https://github.com/HolagundiWorks/ARTO-Desktop/blob/main/docs/design/ui-ux-guidelines.md).

| Part | Size |
| --- | --- |
| Spacing | 4 dp grid |
| Corners of rectangles | 8 dp; round things are true circles, pills fully rounded |
| Font | Noto Sans everywhere: screens, PDFs, pictures and the PC page. No other font is added. On the PC page, Kannada and Devanagari letters use Noto Sans Kannada and Noto Sans Devanagari where the PC has them |
| Type | Light: 300 for text, 400 for labels, titles and small words, 300 at 18 sp and 200 at 24 sp. Sizes of `Type.java`: 11, 13, 14, 18 and 24 sp. All follow the phone's font size, a smaller second line in a choice too, and the row grows with them |
| Icon | 16 dp |
| Button | 28 dp tall |
| Input | 32 dp tall |
| Slider | 2 dp track, 10 dp thumb |
| Switch | 32 × 18 dp |
| Row, and touch target | 36 dp, whatever is drawn |
| Screen edge, between groups | 12 dp |
| Top bar | 40 dp |

- **Colours** are only in `Tokens.java`, as Carbon's White theme, with Carbon Blue for actions. `res/values/colors.xml` repeats those Android draws with, and `assets/web/index.html` has the same colours as CSS variables.
- **Theme** is light only, on the phone and on the PC page, whatever the phone or PC is set to. There is no dark theme and no choice of one, as decided on 25 December 2026.
- **PC page**: text 13 px, titles 14, page titles 18, small words 11. Buttons, inputs and table rows 28 px, toolbars and rows of a list 32, header 40, icons 16, square corners. One filled blue button on a page, the others outlined, and red words where something is deleted.
- **Menu**: five places on a floating bar of frosted glass (`GlassBar.java`). The page runs behind it to the foot of the screen, and a total floats just above it. COBIT's logo stays at the left of the top bar on every page, with the page's name beside it. What is under More stands two in a row. The places have the names and the order of COBIT on the desktop: Projects, Estimates, Agreements, RA bills, then More with Clients, My rate lists, Materials needed, From site, Company profile and the tools, and the settings last. A contract is called an agreement on the screens; its printed document keeps its own wording, and so does the code (`Contract.java`). The PC page has the same order in its header.
- **Projects hold the work** (`Project.java`, `ProjectPages.java`): the app opens on them, and New inside one makes an estimate, a contract, a bill or a material list for it. New in the other lists asks for the project first. Back goes from a document to the project it was opened from. The value of its contracts, what is billed and the balance stand first on its page, with a line on what they leave out.
- **A unit rate contract is paid in stages** (`Stage.java`): its payment schedule names the stages and the part of the value due at each, excluding GST and other taxes, and it applies to every item of the schedule of rates, such as a floor. The advance and the retention are stages like the others, so nothing is recovered or kept back beside them. New bill asks which stage is complete, showing what each still open one comes to, and then for which item, or all, if several have it open; it makes the bill with that stage billed. The bill opens on Stages, where others that are complete can be tapped too. It bills what is due to date less what earlier bills of that agreement have billed. Until the final bill the quantity is that of the agreement, even where the item is measured already: a measurement is kept, shown as waiting, and bills nothing by itself. Only an item without a quantity in the agreement goes by its measurement at once. The final bill, which New bill offers too, goes by the area measured at site, takes the stages that are left but the retention, and settles the difference on all stages billed before it; a retention billed later goes by the measured area as well. An item that is still not measured says so. The advance is one amount, that of all the items together, and is not billed for one alone. A new contract starts with advance 10%, foundation up to the plinth slab 25, slab 35, brickwork 10, internal plaster 7.5, external plaster 5, completion and final measurement 2.5, and retention 5; contracts that have stages keep them. The stage of completion and final measurement is kept back until the work is measured, so only the final bill takes it, or a bill after that. Stages are known by the words "advance", "final measurement" and "retention" in their names. A bill that goes by what an earlier one measured shows those measurements on its own sheet, with the bill they are in, so that its quantity can be checked; measured anew, only the new ones count. A measurement corrected after a later bill was finalised counts as corrected in every draft; finalised bills stay as they are, and the next bill settles the difference. A stage stands in one bill only. Bills of a schedule and other bills never subtract each other; if another bill has the same work as measured, making the bill says so.
- **What the app only guesses** is offered and never done by itself: older documents that seem to belong to a project stand last on its page, under "May belong here". What is said to belong to none is not asked about again.
- **Signature on a PDF**: it never stands alone on a page. When it does not fit, the last two rows with the total and the note go along, or the last clause, or the last four lines of a long one (`BillPdf.java`).
- **Bills from another app** (`BillFile.java`, [bill-import.md](bill-import.md)) come in from a CSV file, under More on the phone and beside From site on the PC page. The bills, what is unusual about each and what is left out are shown first; then they are kept as drafts or as finalised. What cannot be read is never guessed: that bill stays out, and the line is named.
- **Order of a menu**: the work first, then whose it is (company or contractor), then how the app looks and works, then the backup, then Use on PC, and About last with the version and the developer (`Maker.java`). About and the foot of the PC page end the developer's name and email with "Made in Hosapete" and the flag of India. That flag is the one emoji of the app, and the one picture whose colours are not tokens; the PC page draws it, as Windows has no such emoji. It is not on bills, agreements or other prints. In the menu of a document, what changes it comes first, what is made from it next, and Delete last.
- **Cards and icon buttons** have no background, border or elevation. Dividers and space set things apart, and tables have rules between their rows (`Table.java`).
- **Icons for words**: an action that `Popup.sign` knows an icon for is shown as that icon alone, with its name on a long press and for a screen reader. Others keep their words, as do the answers to a question.
- **Details are read first**: those of the contractor, a client, a project, a bill, an estimate, a contract or a material list open read-only, on the phone (`FormEditor.read`, `CobitView.editing`) and on the PC page (`details`, `editor`). Edit unlocks them; Save or Done, or leaving the page, locks them again. A new one opens ready to fill in. Measurements, items and materials are work and stay open until the document is finalised.
- **Measurements** are typed on one screen: a table of the rows so far, then the description, then Nos, L, B and H, then what is being typed over the keys. Letters take the place of the numbers, at the same height, for the description.

`tests/DesignTest.java` checks the contrast of every pair of colours, that the colour file matches the tokens, that nothing brings a dark theme or another font, that no colour or type size is written elsewhere, and that the PC page has its compact sizes, reduced motion, forced colours and visible focus.

## Exceptions

| Standard | What is done instead | Reason |
| --- | --- | --- |
| Kotlin and Jetpack Compose | Java with Material Components (Views) | The app is built without Gradle. Moving it would be a rewrite, with no gain for the person using it. |
| Carbon's React components on the web | One page written by hand to Carbon's specifications | It comes from the phone and has to work without the internet. |
| Carbon's IBM Plex Sans | Noto Sans | One font for all the apps, as decided on 25 December 2026. |
| Carbon icons only | Some icons are drawn in Carbon's style on its 32 unit grid | Carbon's set was not available when they were drawn. Replace them when it is. |
| Material's touch target of 48 dp | 36 dp | The layout is ultra compact, as asked. Small targets are harder to hit for some people. |
| Buttons 28 dp tall | Keys of the calculator and keyboards are taller | They are typed on. |
| Flat surfaces | The menu is frosted glass | It floats over the page. Before Android 12 it is a plain fill. |

## Not checked

TalkBack with someone who uses it, larger system text sizes, a tablet or foldable, and Windows contrast themes on a real PC.
