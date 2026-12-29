# COBIT: Contractor Billing Tool

COBIT is an Android app that turns site measurements into estimates, quotations, contracts and bills, for contractors in India. The same work can be done in the browser of a PC on the same Wi-Fi.

- **Projects** come first: one for each job, with its name, project code, client, location and site address, and a code of its own (**Our code**). Its estimates, agreements, bills and material lists are made and listed inside it, and start with its name and client. Anything can be moved to another project or to none, a finalised document too, since nothing in it changes. Deleting a project leaves its documents. A project is Running or Completed, and shows the value of its contracts, what is billed so far and the balance. The latest finalised version of a contract counts, or the latest there is, and only finalised bills, with a finalised correction copy in place of its original. Contracts from before there were projects get one each, with the code they had. Bills, estimates and material lists from then stand under "May belong here" on the project with the same work and client, and join it once you say so.
- **My rate lists** hold items of work with a unit and a rate. "New version" copies a list under the next version number and leaves the earlier one as it was. Seven trades come with a version 0, their usual items of work without rates: civil, electrician, plumber, painter, tile layer, carpenter and waterproofing. Choose yours under Contractor; make a new version to set your rates. The items are in `assets/items.txt`. **Quotation** exports the rates of a list as a PDF, with terms and conditions you can edit. Items without a rate are left out.
- **Estimates** price the work before it starts. **Make bill** turns one into a bill, with its measurements or with the items and rates only. The estimate stays as it is.
- **Bills** are Running Account Bills, Final Bills or First and Final Bills. Each item is measured in rows of nos × length × breadth × height, in feet and inches or metres as chosen in the settings; negative nos make a deduction. A bill keeps its own copy of the rates. An item with no rate, or whose measurements do not fit its unit, is marked and left out of the total.
- **Earlier bills** are subtracted. A new running or final bill measures all work to date, and COBIT subtracts the quantities that earlier running bills of the same work and client have billed. Only finalised ones count, by date; a finalised correction copy stands in for its original. A bill that is left out because it is not finalised is named. Once the later bill is finalised, what was subtracted stays as it was. An item that is not measured is left alone. For a bill of new work only, choose **New work only** and nothing is subtracted: bills made from site measurements start that way, and so do all bills from before 2.6.
- **Bills from another app** can be imported from a CSV file, with **Import bills** under More or **Import CSV** on the PC. COBIT shows them before it keeps them. [docs/bill-import.md](docs/bill-import.md) has the columns and rules.
- **Only the sizes an item needs** are asked for, following its unit and name: painting asks for length and height, flooring for length and breadth. A size can be **fixed** for an item, such as the 9" thickness of a brick wall, and steel can be measured by diameter. A size box takes a calculation such as `2+3+(4×3)−6`; the result becomes the size and the calculation is noted in the description.
- **Round up**, for each item of a bill in feet and inches, bills lengths up to the next 3", 6", 9" or 12". The sizes measured stay on record and are printed. Metres have two decimals.
- **Material lists** name what a trade needs for a job, with quantity, size or grade, IS standard, make and model. They start from the usual materials of the seven trades, in `assets/materials.txt`. The makes offered are suggestions, "or equal", and the standards should be checked against the current BIS list.
- **Clients** have a list of their own, with address and GSTIN. Choosing one puts those details on the document, and each client shows what was made for them.
- **Contracts** come in five types: civil works, labour, item rate, with material, and unit rate. Each starts with materials and twenty terms usual in India, all of which can be edited, and is edited in four levels: client, rates, materials, terms. "New version" copies a contract and says which levels it changes; a finalised version stays as it was. One can be made from an estimate, with its quantities and discount. A unit rate contract has a fifth level, the payment schedule: stages such as an advance, the slab and the plaster, each a part of the value of every floor or item, excluding taxes. For a running bill, choose the stage that is complete, such as the foundation up to the plinth, and for which floor or all of them: the bill is made with its amount worked out. More stages can be tapped in it. A new contract starts with eight stages usual for work with material, all of which can be edited. The advance is billed for all the floors together. Running bills go by the areas in the agreement; the final bill goes by the areas measured at site and settles the difference. **The terms are a general draft and not legal advice. Have them checked by a lawyer before anyone signs.**
- **Status**: every bill, estimate and contract is a Draft, Under processing or Finalised. A finalised one cannot be edited until its status is changed again, and a finalised bill keeps the client details it was billed with. The PDF says so while it is not final.
- **Discount**: a percentage off the final amount.
- **Financial years** run from April to March. Bills and estimates are listed by year and numbered from 1 in each.
- **Contractor** holds the business name, contact person, registration number, phone, email, address and logo, printed at the top of every PDF saved with letterhead. It is only read until Edit is pressed, as are the details of clients and documents.
- **Amounts exclude GST and all other taxes.** The bill is not a tax invoice, and says so.
- **Settings** choose metric or imperial for every bill and estimate that is not finalised, the terms of quotations, and the daily backup.
- **Use on PC** serves the same screens to a browser at the address, and with the six-digit code, the phone shows. Nothing is installed on the PC and nothing leaves the network. The page is served over HTTPS; see [Security](#security). It switches itself off after two hours without use.

Every PDF is saved **with letterhead** or **without**. Without it, the top 42 mm of every page is left clear, to print on your own letterhead paper. PDFs go to Downloads/COBIT on the phone and can be shared with WhatsApp or another app.

## Site measurements

Every project gets a code of the contractor's own, such as `P26001`, shown as **Our code**. Its agreements take it, and print it as the project code that the site engineer enters. A contract in no project has a code of its own. A contract that is finalised keeps its code when it is moved to another project, because its rate list may already be at the site.

1. Finalise the contract, then tap **Send rate list**. This makes one `.json` file with the project, its items and their rates. Send it by WhatsApp or any other way, and give the site engineer the code.
2. The engineer opens the file with ARTO, enters the code, measures against the items and sends the file back.
3. Open that file with COBIT on the phone, or with **Site measurements** in the bills on the PC. COBIT shows the project, client and amount before it makes the bill.

Two contractors can have the same code, so COBIT also checks a hidden identity in the file. It refuses the project of another contractor, a wrong code, and items that are not in the contract. Rates always come from the contract stored here, never from the file. The same measurements sent again update their bill until it is finalised.

### GPS tag and correction copies

With **GPS** switched on, a measurement recorded within a good fix is sealed with its place and time by a key that stays in the phone. Changing a size removes the tag; changing the description does not. To correct a tagged sheet, make a **correction copy**: the original stays as it was, and the copy highlights every row added, changed or taken out, with the original figures under it.

A bill with tagged measurements carries a **GPS tag** of its own at the end of the PDF: the place and time of the latest one, and how many of the measurements were taken on site. It is not where the phone was when the bill was saved.

The tag shows that the figures were not altered after they were recorded on that phone. It does not prove who recorded them, and places from an app that fakes locations are refused only where Android reports them.

### Security code

Every bill's PDF has a **QR code** (`BillCode.java`, `Qr.java`): a small one beside the page number on every page, and a large one at the end with its words printed beside it. A phone's camera reads it as plain words: the bill, its date and amount, the GPS tag, the phones it was measured on, when it was last saved, and the fingerprint of the phone that made it. A signature follows, made with the key that seals the measurements. Estimates and quotations have none.

To test one, tap **More, Check a bill code** and hold the camera over it (`ScanPage.java`, `QrReader.java`). No picture is kept. COBIT says whether the words are as they were signed, whether this phone made them, and whether the bill here has changed since. Text copied from another scanner can be tested there too. ARTO checks the same codes in its settings.

**Measured on** names the phones by app, model and fingerprint. ARTO signs the measurements it sends, so a bill made from them names ARTO's phone, and says "edited since" once a figure is changed in COBIT. If the file was changed on the way, COBIT warns and does not name the phone. Measurements typed before 2.8 have no phone, and are given as unknown.

- The fingerprint is that of the app's key, not a serial number. ARTO and COBIT on one phone have one each. Reinstalling the app or moving to another phone makes a new one.
- The code vouches for what it says, not for the paper around it: compare its words with the printed bill. Anyone with the app can sign a bill of their own, so compare the fingerprint with that on earlier bills too.
- Bills finalised before 2.7 say that the last save was not recorded.

## Backup

**Daily backup** is on from the start. On each day with changes it saves one file in Downloads/COBIT and keeps the last 30. **Connect**, beside Google Drive in the settings, also keeps one file, `COBIT backup.json`, up to date in a folder you choose there. It needs the Google Drive app, signed in, on the phone. COBIT is given that one file and sees nothing else in your Drive.

**Backup**, in the settings of the phone or on the Company profile page of the PC, saves the contractor's details, logo, terms, clients, projects, bills, estimates, contracts, item lists and material lists as one JSON file. Restoring it replaces what is on the phone, of which a copy is saved in Downloads/COBIT first. Set a **Backup password** in the settings to encrypt the files. [ARLU](https://github.com/HolagundiWorks), The Architect's Launcher, also includes COBIT in its backups if both are signed with the same key.

## COBIT on the PC

The app syncs with COBIT on the desktop over the same Wi-Fi, at the address it shows for a PC's browser.

1. On the phone, open **More, Use on PC** and start it.
2. On the PC, open **File, Phone** in COBIT, enter the address and the code, and compare the fingerprint. The code is needed only the first time.
3. Projects and clients go both ways. The details of a project that is on both are changed on the PC. The contractor's frozen agreements come here with their rates.
4. Open such an agreement, tap **New bill**, measure the work and tap **Send to office**. Item references and measurements are sent, never rates.
5. The office takes the bill or returns it with a note, and the phone shows which. A bill that was taken cannot be changed on the phone.

They sync by themselves while COBIT is open on the PC and **Use on PC** is on. The phone rounds each row to two decimals, so the PC's amount can differ slightly, and it is the one that stands. Units that only the PC can measure are left out and counted. Estimates, rate lists, material lists and agreements made on the phone stay there. The key for the PC is encrypted on the phone and is not in the backups.

## Security

- **On the phone** everything entered is encrypted with AES-256-GCM. The key is sealed by one in Android's key store that cannot leave the phone (`Vault.java`). Data from earlier versions is taken over once, after it was read back and compared. If the phone loses its key, as a reset of its security can cause, only a backup brings the data back.
- **On the network** the PC page is HTTPS only, TLS 1.2 or 1.3, with a self-signed certificate made on the phone (`Tls.java`, `SelfSigned.java`). No authority vouches for an address inside a home or office, so the browser warns once; the phone shows the certificate's SHA-256 fingerprint to compare. The page still needs the six-digit code. COBIT on the PC gives that code once and gets a key; the phone proves the key for its certificate (HMAC-SHA-256) before the PC sends anything (`Office.java`).
- **Backups** are encrypted once a password is set (PBKDF2 with 200,000 rounds, AES-256-GCM). Without one, whoever has the file can read it. A forgotten password cannot be recovered.
- PDFs, rate lists and measurement files that are sent to others are not encrypted.

## Build on Windows

The app is plain Java with Material Components, built directly with the Android SDK tools, without Gradle. Place these in `tools`, which is not committed:

```text
tools/jdk/<JDK 17 distribution>/
tools/build-tools/android-14/        aapt2.exe, d8.bat, zipalign.exe, apksigner.bat
tools/platform/android-12/android.jar
tools/libs/                          the files listed in libs.txt, with their sizes and addresses
```

Then:

```powershell
.\Build-Cobit.ps1
.\Test-Cobit.ps1
adb install -r COBIT.apk
```

`Build-Cobit.ps1 -Trial` makes `out\CobitTrial.apk`, a copy with data of its own that installs beside the real app.

The first build makes a signing key, `signing.jks`, which is not committed. Keep it: an update installs only if it is signed with the same key.

## Design

The phone app is laid out for an upright screen. The PC page follows the component specifications of the [Carbon Design System](https://carbondesignsystem.com/) v11, written by hand so that it needs no internet. The app is Material 3 in Carbon's colours. Both have one light theme. [docs/design-standard.md](docs/design-standard.md) says how, and lists the exceptions.

## Licence

COBIT is open source under the [Apache License 2.0](LICENSE). See also [NOTICE](NOTICE).

## Developer

Developed by Holagundi Works, [office@hcworks.in](mailto:office@hcworks.in). Made in Hosapete 🇮🇳. Source code: [github.com/HolagundiWorks](https://github.com/HolagundiWorks).

## Third-party assets

- [Noto Sans](assets/NotoSans-LICENSE.txt), SIL Open Font License
- [Material Symbols](assets/MaterialSymbols-LICENSE.md) and [Carbon icons](assets/Carbon-Icons-LICENSE.txt), Apache 2.0
- The libraries in `libs.txt`, mostly Apache 2.0
- The calculation rules in `ArchiCalc.java` are ported from [Archi-Calc](https://github.com/HolagundiWorks/Archi-Calc), Apache 2.0
