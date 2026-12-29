# Bills from a CSV file

COBIT reads bills and estimates that were made with another app, from a CSV file that app exports. On the phone, tap **More, Import bills**. On the PC page, press **Import CSV** above the RA bills. Nothing is kept until you have seen the list of bills and chosen **As drafts** or **As finalised**.

[bills-example.csv](../assets/bills-example.csv) shows the format. The PC page offers it for download.

## The file

- One row for each item of work. Rows with the same bill number, date and client make one bill. A row with no bill number belongs to the bill above it.
- The first rows may be a heading, such as `Bill no: 7` or `Client, Mr Example`. Those serve the bills that do not say so themselves.
- Columns are known by their names, in any order. Others are left alone.
- Commas, semicolons, tabs or `|` part the columns. UTF-8, UTF-16 and Windows-1252 are read. An Excel workbook has to be saved as CSV first.

| Column | Names it is known by, among others |
| --- | --- |
| Bill number | Bill no, Invoice no, RA bill no, Voucher no, Estimate no |
| Date | Date, Bill date, Invoice date |
| Client | Client, Customer name, Party name, Bill to |
| Work | Work, Name of work, Project, Site |
| Type | Type, Bill type, Voucher type: running, final, first and final, or estimate |
| Item | Item, Item name, Description, Particulars, Product |
| Unit | Unit, UOM, Per |
| Measurement | Nos, Length, Breadth or Width, Height or Depth |
| Quantity | Quantity this bill, Quantity, Qty |
| Rate | Rate, Unit price, Price |
| Amount | Taxable value, Amount, Value |
| Discount | Discount % |
| Remarks | Remarks, Notes, Location |

## What is done with it

- **Dates** are read day first, as 05/04/2026 for 5 April. If a date in the file can only be month first, all of them are, and COBIT says so.
- **Quantity × rate** is what COBIT bills. If the amounts in the file add up to something else, both figures are shown.
- **Taxes** are left out, as in every bill of COBIT, and so are lines of totals, taxes and rounding.
- **A quantity without sizes** stays as it is, with up to three decimals. Sizes are kept when they come to the quantity in the file; otherwise the quantity stands and the sizes go into the description. Sizes are in feet for items in feet, and in metres for the others.
- **A unit COBIT does not have** is written into the name of the item, which is then billed in Nos.
- **An amount without a quantity** becomes one lump sum. A file with only a total for each bill gives bills of one line. The total is taken without tax if the file has the tax in a column.
- **The bill's own quantity** is needed, not the total to date. An imported bill subtracts nothing from itself.
- **Finalised** bills count as billed: they are in the totals of their project, and the next running bill of the same work and client subtracts them. Drafts count for nothing until they are finalised.
- **A bill that is here already**, with the same number, date and client, is left out, so a file can be imported twice.
- **A bill with a figure or date that cannot be read** is left out as a whole, with the line that is wrong. The others can still be imported.
- **Project**: a bill joins the project with the same name as its work, if there is just one. Otherwise it is offered under "May belong here".
- Clients are not added to the client list. The name is on the bill, and is linked to a client of that name.

The bill says which file it came from, as "As per". Its security code gives the phone it was measured on as not recorded.
