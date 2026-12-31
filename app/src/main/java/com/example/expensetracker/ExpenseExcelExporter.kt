package com.example.expensetracker

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

/**
 * Generates a styled multi-sheet OOXML (.xlsx) workbook with zero external dependencies.
 * Sheets:
 *  1. Summary (title banner, KPI cards, spending by category, member summary, split balances)
 *  2. Expenses (styled transaction ledger with type badges, frozen header, auto-filter, SUM formula)
 *  3. Contributions (for shared/split groups: per-member payment/share/net breakdown with formulas)
 */
object ExpenseExcelExporter {

    private const val XLSX_MIME =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    data class Settlement(
        val fromMemberId: String,
        val toMemberId: String,
        val amount: Double
    )

    data class FamilySummary(
        val familyName: String,
        val memberCount: Int,
        val totalRatio: Double,
        val totalPaid: Double,
        val netBalance: Double
    )

    data class FamilySettlement(
        val fromFamily: String,
        val toFamily: String,
        val amount: Double
    )

    data class ExportResult(
        val uri: Uri,
        val fileName: String
    )

    fun suggestedFileName(groupName: String): String {
        val safeGroup = groupName.trim()
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "Expenses" }
            .take(40)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "${safeGroup}_Expenses_$stamp.xlsx"
    }

    fun computeSplitBalances(expenses: List<Expense>): Pair<Map<String, Double>, List<Settlement>> {
        val netByMember = mutableMapOf<String, Double>()
        expenses.forEach { expense ->
            if (expense.resolvedType != EXPENSE_TYPE_SPLIT || expense.splitShares.isEmpty()) return@forEach
            expense.resolvedPayers.forEach { payer ->
                netByMember[payer.memberId] = (netByMember[payer.memberId] ?: 0.0) + payer.amount
            }
            expense.splitShares.forEach { share ->
                netByMember[share.memberId] = (netByMember[share.memberId] ?: 0.0) - share.amount
            }
        }
        val debtors = netByMember
            .filter { it.value < -0.009 }
            .map { it.key to -it.value }
            .sortedByDescending { it.second }
            .toMutableList()
        val creditors = netByMember
            .filter { it.value > 0.009 }
            .map { it.key to it.value }
            .sortedByDescending { it.second }
            .toMutableList()

        val settlements = mutableListOf<Settlement>()
        var dIdx = 0
        var cIdx = 0
        while (dIdx < debtors.size && cIdx < creditors.size) {
            val (debtorId, debt) = debtors[dIdx]
            val (creditorId, credit) = creditors[cIdx]
            val transfer = minOf(debt, credit)
            if (transfer > 0.009) {
                settlements += Settlement(debtorId, creditorId, transfer)
            }
            val newDebt = debt - transfer
            val newCredit = credit - transfer
            if (newDebt <= 0.009) dIdx++ else debtors[dIdx] = debtorId to newDebt
            if (newCredit <= 0.009) cIdx++ else creditors[cIdx] = creditorId to newCredit
        }
        return netByMember to settlements
    }

    fun computeFamilyBalances(
        members: List<GroupMember>,
        expenses: List<Expense>,
        memberNames: Map<String, String>,
        families: List<GroupFamily> = emptyList()
    ): Pair<List<FamilySummary>, List<FamilySettlement>> {
        val (netByMember, _) = computeSplitBalances(expenses)
        val paidByMember = mutableMapOf<String, Double>()
        expenses.forEach { exp ->
            if (exp.isSettlement) return@forEach
            exp.resolvedPayers.forEach { p ->
                paidByMember[p.memberId] = (paidByMember[p.memberId] ?: 0.0) + p.amount
            }
        }
        val buckets = MultiFamilyHelper.buildFamilyBuckets(
            families = families,
            members = members,
            includeEmptyFamilies = true
        )
        val summaries = buckets.map { bucket ->
            val famName = if (bucket.family == null && bucket.key.startsWith("unassigned_")) {
                bucket.members.firstOrNull()?.let { memberNames[it.id] ?: it.name } ?: bucket.name
            } else {
                bucket.name
            }
            val famTargetId = bucket.family?.let { MultiFamilyHelper.familyTargetId(it.id) }
            val extraPaid = famTargetId?.let { paidByMember[it] ?: 0.0 } ?: 0.0
            val extraNet = famTargetId?.let { netByMember[it] ?: 0.0 } ?: 0.0
            FamilySummary(
                familyName = famName,
                memberCount = bucket.members.size,
                totalRatio = bucket.effectiveRatio,
                totalPaid = bucket.members.sumOf { paidByMember[it.id] ?: 0.0 } + extraPaid,
                netBalance = bucket.members.sumOf { netByMember[it.id] ?: 0.0 } + extraNet
            )
        }.sortedByDescending { it.totalPaid }

        val debtors = summaries
            .filter { it.netBalance < -0.009 }
            .map { it.familyName to -it.netBalance }
            .sortedByDescending { it.second }
            .toMutableList()
        val creditors = summaries
            .filter { it.netBalance > 0.009 }
            .map { it.familyName to it.netBalance }
            .sortedByDescending { it.second }
            .toMutableList()

        val settlements = mutableListOf<FamilySettlement>()
        var dIdx = 0
        var cIdx = 0
        while (dIdx < debtors.size && cIdx < creditors.size) {
            val (debtor, debt) = debtors[dIdx]
            val (creditor, credit) = creditors[cIdx]
            val transfer = minOf(debt, credit)
            if (transfer > 0.009) settlements += FamilySettlement(debtor, creditor, transfer)
            val newDebt = debt - transfer
            val newCredit = credit - transfer
            if (newDebt <= 0.009) dIdx++ else debtors[dIdx] = debtor to newDebt
            if (newCredit <= 0.009) cIdx++ else creditors[cIdx] = creditor to newCredit
        }
        return summaries to settlements
    }

    fun saveToDownloads(
        context: Context,
        group: ExpenseGroup?,
        groupName: String,
        members: List<GroupMember>,
        expenses: List<Expense>,
        memberNames: Map<String, String>,
        families: List<GroupFamily> = emptyList()
    ): ExportResult {
        val fileName = suggestedFileName(groupName)
        val bytes = buildWorkbookBytes(group, groupName, members, expenses, memberNames, families)

        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, XLSX_MIME)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Couldn't create Excel file in Downloads.")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: throw IllegalStateException("Couldn't open output stream for Excel file.")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return ExportResult(uri, fileName)
            } catch (err: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw err
            }
        }
        throw UnsupportedOperationException("Use document picker on Android 8.1 or lower.")
    }

    fun writeToOutputStream(
        out: OutputStream,
        group: ExpenseGroup?,
        groupName: String,
        members: List<GroupMember>,
        expenses: List<Expense>,
        memberNames: Map<String, String>,
        families: List<GroupFamily> = emptyList()
    ) {
        val bytes = buildWorkbookBytes(group, groupName, members, expenses, memberNames, families)
        out.write(bytes)
        out.flush()
    }

    fun buildWorkbookBytes(
        group: ExpenseGroup?,
        groupName: String,
        members: List<GroupMember>,
        expenses: List<Expense>,
        memberNames: Map<String, String>,
        families: List<GroupFamily> = emptyList()
    ): ByteArray {
        val isPersonal = group?.isPersonal == true
        val includeContributions = !isPersonal
        val displayItems = ExpenseRowUi.groupExpensesForDisplay(expenses)
        val generatedText = SimpleDateFormat("MMM d, yyyy 'at' h:mm a", Locale.getDefault()).format(Date())
        val currentMonthPrefix = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

        val summaryXml = buildSummarySheet(
            groupName = groupName,
            isPersonal = isPersonal,
            isMultiFamily = group?.isMultiFamily == true,
            families = families,
            members = members,
            expenses = expenses,
            displayItemCount = displayItems.size,
            memberNames = memberNames,
            generatedText = generatedText,
            currentMonthPrefix = currentMonthPrefix
        )
        val expensesXml = buildExpensesSheet(
            groupName = groupName,
            displayItems = displayItems,
            memberNames = memberNames,
            generatedText = generatedText
        )
        val contributionsXml = if (includeContributions) {
            buildContributionsSheet(
                groupName = groupName,
                displayItems = displayItems,
                memberNames = memberNames,
                generatedText = generatedText
            )
        } else {
            null
        }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun put(path: String, xml: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put("[Content_Types].xml", contentTypesXml(includeContributions))
            put("_rels/.rels", rootRelsXml())
            put("xl/workbook.xml", workbookXml(includeContributions))
            put("xl/_rels/workbook.xml.rels", workbookRelsXml(includeContributions))
            put("xl/styles.xml", stylesXml())
            put("xl/worksheets/sheet1.xml", summaryXml)
            put("xl/worksheets/sheet2.xml", expensesXml)
            if (contributionsXml != null) {
                put("xl/worksheets/sheet3.xml", contributionsXml)
            }
        }
        return baos.toByteArray()
    }

    // -------------------------------------------------------------------------
    // Style indices (must match <cellXfs> order in stylesXml())
    // -------------------------------------------------------------------------
    private const val S_DEFAULT = 0
    private const val S_BANNER = 1
    private const val S_SUBTITLE = 2
    private const val S_SECTION = 3
    private const val S_HEADER_LEFT = 4
    private const val S_HEADER_CENTER = 5
    private const val S_HEADER_RIGHT = 6
    private const val S_TEXT_EVEN = 7
    private const val S_TEXT_ODD = 8
    private const val S_TEXT_CENTER_EVEN = 9
    private const val S_TEXT_CENTER_ODD = 10
    private const val S_WRAP_EVEN = 11
    private const val S_WRAP_ODD = 12
    private const val S_CURRENCY_EVEN = 13
    private const val S_CURRENCY_ODD = 14
    private const val S_PERCENT_EVEN = 15
    private const val S_PERCENT_ODD = 16
    private const val S_TOTAL_LABEL = 17
    private const val S_TOTAL_CURRENCY = 18
    private const val S_TOTAL_PERCENT = 19
    private const val S_KPI_LABEL = 20
    private const val S_KPI_CURRENCY = 21
    private const val S_KPI_COUNT = 22
    private const val S_TAG_SOLO = 23
    private const val S_TAG_SHARED = 24
    private const val S_TAG_SPLIT = 25
    private const val S_OWE_TEXT_EVEN = 26
    private const val S_OWE_TEXT_ODD = 27
    private const val S_GET_TEXT_EVEN = 28
    private const val S_GET_TEXT_ODD = 29
    private const val S_SETTLED_EVEN = 30
    private const val S_SETTLED_ODD = 31
    private const val S_OWE_CURRENCY = 32
    private const val S_GET_CURRENCY = 33
    private const val S_NET_EVEN_POS = 34
    private const val S_NET_EVEN_NEG = 35
    private const val S_NET_ODD_POS = 36
    private const val S_NET_ODD_NEG = 37
    private const val S_TOTAL_SIGNED_CURRENCY = 38

    // -------------------------------------------------------------------------
    // Sheet 1: Summary Dashboard
    // -------------------------------------------------------------------------
    private fun buildSummarySheet(
        groupName: String,
        isPersonal: Boolean,
        isMultiFamily: Boolean,
        families: List<GroupFamily>,
        members: List<GroupMember>,
        expenses: List<Expense>,
        displayItemCount: Int,
        memberNames: Map<String, String>,
        generatedText: String,
        currentMonthPrefix: String
    ): String {
        val sb = StringBuilder()
        val merges = mutableListOf<String>()
        val rows = StringBuilder()

        val nonSettlement = expenses.filter { !it.isSettlement }
        val totalSpent = nonSettlement.sumOf { it.amount }
        val thisMonthSpent = nonSettlement.filter { it.date.startsWith(currentMonthPrefix) }.sumOf { it.amount }
        val lastExpenseRow = 4 + displayItemCount
        val totalFormula = if (displayItemCount > 0) "SUM(Expenses!G5:G$lastExpenseRow)" else "0"

        var r = 1
        // Row 1: Title banner
        rows.append(rowXml(r, 34.0) {
            append(strCell("A$r", "$groupName — Expense Report", S_BANNER))
            for (col in listOf("B", "C", "D")) append(emptyCell("$col$r", S_BANNER))
        })
        merges += "A$r:D$r"
        r++

        // Row 2: Subtitle
        val memberLabel = if (members.size == 1) "1 member" else "${members.size} members"
        val txLabel = if (displayItemCount == 1) "1 transaction" else "$displayItemCount transactions"
        rows.append(rowXml(r, 20.0) {
            append(strCell("A$r", "Generated $generatedText  •  $txLabel  •  $memberLabel", S_SUBTITLE))
            for (col in listOf("B", "C", "D")) append(emptyCell("$col$r", S_SUBTITLE))
        })
        merges += "A$r:D$r"
        r++

        // Row 3: spacer
        rows.append(rowXml(r, 12.0) {})
        r++

        // Rows 4-5: KPI Cards
        rows.append(rowXml(r, 18.0) {
            append(strCell("A$r", "TOTAL SPENT", S_KPI_LABEL))
            append(strCell("B$r", "THIS MONTH", S_KPI_LABEL))
            append(strCell("C$r", "TRANSACTIONS", S_KPI_LABEL))
            append(strCell("D$r", "MEMBERS", S_KPI_LABEL))
        })
        r++
        rows.append(rowXml(r, 28.0) {
            append(formulaNumCell("A$r", totalFormula, totalSpent, S_KPI_CURRENCY))
            append(numCell("B$r", thisMonthSpent, S_KPI_CURRENCY))
            append(numCell("C$r", displayItemCount.toDouble(), S_KPI_COUNT))
            append(numCell("D$r", members.size.toDouble(), S_KPI_COUNT))
        })
        r++

        // Spacer
        rows.append(rowXml(r, 14.0) {})
        r++

        // Section: Spending by Category
        rows.append(rowXml(r, 22.0) {
            append(strCell("A$r", "Spending by Category", S_SECTION))
            for (col in listOf("B", "C", "D")) append(emptyCell("$col$r", S_SECTION))
        })
        merges += "A$r:D$r"
        r++

        rows.append(rowXml(r, 24.0) {
            append(strCell("A$r", "Category", S_HEADER_LEFT))
            append(strCell("B$r", "Amount (₹)", S_HEADER_RIGHT))
            append(strCell("C$r", "Share", S_HEADER_RIGHT))
            append(strCell("D$r", "Items", S_HEADER_CENTER))
        })
        r++

        val categoryGroups = nonSettlement.groupBy { it.category }
            .map { (cat, list) -> Triple(cat, list.sumOf { it.amount }, list.size) }
            .sortedByDescending { it.second }
        val catStartRow = r
        val catTotalRow = catStartRow + maxOf(categoryGroups.size, 1)

        if (categoryGroups.isEmpty()) {
            rows.append(rowXml(r, 21.0) {
                append(strCell("A$r", "No expenses recorded", S_TEXT_EVEN))
                append(numCell("B$r", 0.0, S_CURRENCY_EVEN))
                append(numCell("C$r", 0.0, S_PERCENT_EVEN))
                append(numCell("D$r", 0.0, S_TEXT_CENTER_EVEN))
            })
            r++
        } else {
            categoryGroups.forEachIndexed { idx, (cat, amount, count) ->
                val odd = idx % 2 == 1
                val share = if (totalSpent > 0.0) amount / totalSpent else 0.0
                rows.append(rowXml(r, 21.0) {
                    append(strCell("A$r", cat, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                    append(numCell("B$r", amount, if (odd) S_CURRENCY_ODD else S_CURRENCY_EVEN))
                    append(
                        formulaNumCell(
                            "C$r",
                            "IF(B$catTotalRow>0,B$r/B$catTotalRow,0)",
                            share,
                            if (odd) S_PERCENT_ODD else S_PERCENT_EVEN
                        )
                    )
                    append(numCell("D$r", count.toDouble(), if (odd) S_TEXT_CENTER_ODD else S_TEXT_CENTER_EVEN))
                })
                r++
            }
        }
        val catSumFormula = if (categoryGroups.isNotEmpty()) "SUM(B$catStartRow:B${r - 1})" else "0"
        val catCntFormula = if (categoryGroups.isNotEmpty()) "SUM(D$catStartRow:D${r - 1})" else "0"
        rows.append(rowXml(r, 23.0) {
            append(strCell("A$r", "Total", S_TOTAL_LABEL))
            append(formulaNumCell("B$r", catSumFormula, totalSpent, S_TOTAL_CURRENCY))
            append(numCell("C$r", if (totalSpent > 0.0) 1.0 else 0.0, S_TOTAL_PERCENT))
            append(formulaNumCell("D$r", catCntFormula, expenses.size.toDouble(), S_TOTAL_LABEL))
        })
        r++

        if (!isPersonal) {
            // Spacer
            rows.append(rowXml(r, 14.0) {})
            r++

            val (splitNetByMember, settlements) = computeSplitBalances(expenses)

            // Section: Member Summary
            rows.append(rowXml(r, 22.0) {
                append(strCell("A$r", "Member Summary", S_SECTION))
                for (col in listOf("B", "C", "D")) append(emptyCell("$col$r", S_SECTION))
            })
            merges += "A$r:D$r"
            r++

            rows.append(rowXml(r, 24.0) {
                append(strCell("A$r", "Member", S_HEADER_LEFT))
                append(strCell("B$r", "Email / Phone", S_HEADER_LEFT))
                append(strCell("C$r", "Total Paid (₹)", S_HEADER_RIGHT))
                append(strCell("D$r", "Split Status", S_HEADER_CENTER))
            })
            r++

            val memStartRow = r
            members.forEachIndexed { idx, member ->
                val odd = idx % 2 == 1
                val displayName = memberNames[member.id] ?: member.name
                val contact = member.email?.takeIf { it.isNotBlank() }
                    ?: member.phone?.takeIf { it.isNotBlank() }
                    ?: "—"
                val net = splitNetByMember[member.id] ?: 0.0
                val (statusText, statusStyle) = when {
                    net < -0.009 -> {
                        val verb = if (displayName == "You") "Owe" else "Owes"
                        "$verb ₹${formatAmount(-net)}" to (if (odd) S_OWE_TEXT_ODD else S_OWE_TEXT_EVEN)
                    }
                    net > 0.009 -> "Gets back ₹${formatAmount(net)}" to (if (odd) S_GET_TEXT_ODD else S_GET_TEXT_EVEN)
                    else -> "Settled" to (if (odd) S_SETTLED_ODD else S_SETTLED_EVEN)
                }
                rows.append(rowXml(r, 21.0) {
                    val nameCell = if (isMultiFamily) {
                        val famName = member.familyId?.let { fid -> families.firstOrNull { it.id == fid }?.name }
                            ?: member.family?.takeIf { it.isNotBlank() }
                        if (!famName.isNullOrBlank()) "$displayName ($famName)" else displayName
                    } else {
                        displayName
                    }
                    append(strCell("A$r", nameCell, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                    append(strCell("B$r", contact, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                    append(numCell("C$r", member.contribution, if (odd) S_CURRENCY_ODD else S_CURRENCY_EVEN))
                    append(strCell("D$r", statusText, statusStyle))
                })
                r++
            }
            val memSumFormula = if (members.isNotEmpty()) "SUM(C$memStartRow:C${r - 1})" else "0"
            rows.append(rowXml(r, 23.0) {
                append(strCell("A$r", "Total", S_TOTAL_LABEL))
                append(emptyCell("B$r", S_TOTAL_LABEL))
                append(formulaNumCell("C$r", memSumFormula, members.sumOf { it.contribution }, S_TOTAL_CURRENCY))
                append(emptyCell("D$r", S_TOTAL_LABEL))
            })
            r++

            if (isMultiFamily && (families.isNotEmpty() || members.any { !it.family.isNullOrBlank() })) {
                val (familySummaries, familySettlements) =
                    computeFamilyBalances(members, expenses, memberNames, families)
                rows.append(rowXml(r, 14.0) {})
                r++
                rows.append(rowXml(r, 22.0) {
                    append(strCell("A$r", "Family Summary", S_SECTION))
                    for (col in listOf("B", "C", "D")) append(emptyCell("$col$r", S_SECTION))
                })
                merges += "A$r:D$r"
                r++
                rows.append(rowXml(r, 24.0) {
                    append(strCell("A$r", "Family", S_HEADER_LEFT))
                    append(strCell("B$r", "Members / Ratio", S_HEADER_CENTER))
                    append(strCell("C$r", "Total Paid (₹)", S_HEADER_RIGHT))
                    append(strCell("D$r", "Balance", S_HEADER_CENTER))
                })
                r++
                val famStartRow = r
                familySummaries.forEachIndexed { idx, fs ->
                    val odd = idx % 2 == 1
                    val meta = "${fs.memberCount} ${if (fs.memberCount == 1) "member" else "members"} · Ratio ${formatRatioShort(fs.totalRatio)}"
                    val (statusText, statusStyle) = when {
                        fs.netBalance < -0.009 -> "Owes ₹${formatAmount(-fs.netBalance)}" to (if (odd) S_OWE_TEXT_ODD else S_OWE_TEXT_EVEN)
                        fs.netBalance > 0.009 -> "Gets back ₹${formatAmount(fs.netBalance)}" to (if (odd) S_GET_TEXT_ODD else S_GET_TEXT_EVEN)
                        else -> "Settled" to (if (odd) S_SETTLED_ODD else S_SETTLED_EVEN)
                    }
                    rows.append(rowXml(r, 21.0) {
                        append(strCell("A$r", fs.familyName, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                        append(strCell("B$r", meta, if (odd) S_TEXT_CENTER_ODD else S_TEXT_CENTER_EVEN))
                        append(numCell("C$r", fs.totalPaid, if (odd) S_CURRENCY_ODD else S_CURRENCY_EVEN))
                        append(strCell("D$r", statusText, statusStyle))
                    })
                    r++
                }
                rows.append(rowXml(r, 23.0) {
                    append(strCell("A$r", "Total", S_TOTAL_LABEL))
                    append(emptyCell("B$r", S_TOTAL_LABEL))
                    append(formulaNumCell("C$r", "SUM(C$famStartRow:C${r - 1})", familySummaries.sumOf { it.totalPaid }, S_TOTAL_CURRENCY))
                    append(emptyCell("D$r", S_TOTAL_LABEL))
                })
                r++

                if (familySettlements.isNotEmpty()) {
                    rows.append(rowXml(r, 14.0) {})
                    r++
                    rows.append(rowXml(r, 22.0) {
                        append(strCell("A$r", "Family Balances (Who Owes Whom)", S_SECTION))
                        for (col in listOf("B", "C", "D")) append(emptyCell("$col$r", S_SECTION))
                    })
                    merges += "A$r:D$r"
                    r++
                    rows.append(rowXml(r, 24.0) {
                        append(strCell("A$r", "From Family", S_HEADER_LEFT))
                        append(strCell("B$r", "Action", S_HEADER_CENTER))
                        append(strCell("C$r", "To Family", S_HEADER_LEFT))
                        append(strCell("D$r", "Amount (₹)", S_HEADER_RIGHT))
                    })
                    r++
                    val fsStart = r
                    familySettlements.forEachIndexed { idx, fs ->
                        val odd = idx % 2 == 1
                        rows.append(rowXml(r, 21.0) {
                            append(strCell("A$r", fs.fromFamily, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                            append(strCell("B$r", "owes", if (odd) S_TEXT_CENTER_ODD else S_TEXT_CENTER_EVEN))
                            append(strCell("C$r", fs.toFamily, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                            append(numCell("D$r", fs.amount, S_OWE_CURRENCY))
                        })
                        r++
                    }
                    rows.append(rowXml(r, 23.0) {
                        append(strCell("A$r", "Total Unsettled", S_TOTAL_LABEL))
                        append(emptyCell("B$r", S_TOTAL_LABEL))
                        append(emptyCell("C$r", S_TOTAL_LABEL))
                        append(formulaNumCell("D$r", "SUM(D$fsStart:D${r - 1})", familySettlements.sumOf { it.amount }, S_TOTAL_CURRENCY))
                    })
                    r++
                }
            }

            // Section: Split Balances (Who Owes Whom)
            if (settlements.isNotEmpty()) {
                rows.append(rowXml(r, 14.0) {})
                r++

                rows.append(rowXml(r, 22.0) {
                    append(strCell("A$r", "Split Balances (Who Owes Whom)", S_SECTION))
                    for (col in listOf("B", "C", "D")) append(emptyCell("$col$r", S_SECTION))
                })
                merges += "A$r:D$r"
                r++

                rows.append(rowXml(r, 24.0) {
                    append(strCell("A$r", "From", S_HEADER_LEFT))
                    append(strCell("B$r", "Action", S_HEADER_CENTER))
                    append(strCell("C$r", "To", S_HEADER_LEFT))
                    append(strCell("D$r", "Amount (₹)", S_HEADER_RIGHT))
                })
                r++

                val setStartRow = r
                settlements.forEachIndexed { idx, s ->
                    val odd = idx % 2 == 1
                    val fromName = memberNames[s.fromMemberId] ?: "Unknown"
                    val toName = memberNames[s.toMemberId] ?: "Unknown"
                    val verb = if (fromName == "You") "owe" else "owes"
                    rows.append(rowXml(r, 21.0) {
                        append(strCell("A$r", fromName, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                        append(strCell("B$r", verb, if (odd) S_TEXT_CENTER_ODD else S_TEXT_CENTER_EVEN))
                        append(strCell("C$r", toName, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                        append(numCell("D$r", s.amount, S_OWE_CURRENCY))
                    })
                    r++
                }
                rows.append(rowXml(r, 23.0) {
                    append(strCell("A$r", "Total Unsettled", S_TOTAL_LABEL))
                    append(emptyCell("B$r", S_TOTAL_LABEL))
                    append(emptyCell("C$r", S_TOTAL_LABEL))
                    append(
                        formulaNumCell(
                            "D$r",
                            "SUM(D$setStartRow:D${r - 1})",
                            settlements.sumOf { it.amount },
                            S_TOTAL_CURRENCY
                        )
                    )
                })
            }
        }

        sb.append(XML_HEADER)
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        sb.append("<sheetViews><sheetView showGridLines=\"0\" workbookViewId=\"0\"/></sheetViews>")
        sb.append("<sheetFormatPr defaultRowHeight=\"20\"/>")
        sb.append("<cols>")
        sb.append(colXml(1, 26.0))
        sb.append(colXml(2, 30.0))
        sb.append(colXml(3, 18.0))
        sb.append(colXml(4, 24.0))
        sb.append("</cols>")
        sb.append("<sheetData>").append(rows).append("</sheetData>")
        if (merges.isNotEmpty()) {
            sb.append("<mergeCells count=\"${merges.size}\">")
            merges.forEach { sb.append("<mergeCell ref=\"$it\"/>") }
            sb.append("</mergeCells>")
        }
        sb.append("<pageMargins left=\"0.5\" right=\"0.5\" top=\"0.6\" bottom=\"0.6\" header=\"0.3\" footer=\"0.3\"/>")
        sb.append("<pageSetup orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
        sb.append("</worksheet>")
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // Sheet 2: Expenses Ledger
    // -------------------------------------------------------------------------
    private fun buildExpensesSheet(
        groupName: String,
        displayItems: List<List<Expense>>,
        memberNames: Map<String, String>,
        generatedText: String
    ): String {
        val sb = StringBuilder()
        val rows = StringBuilder()

        var r = 1
        rows.append(rowXml(r, 32.0) {
            append(strCell("A$r", "$groupName — All Expenses", S_BANNER))
            for (col in listOf("B", "C", "D", "E", "F", "G", "H")) append(emptyCell("$col$r", S_BANNER))
        })
        r++
        rows.append(rowXml(r, 20.0) {
            append(strCell("A$r", "Generated $generatedText  •  ${displayItems.size} transactions", S_SUBTITLE))
            for (col in listOf("B", "C", "D", "E", "F", "G", "H")) append(emptyCell("$col$r", S_SUBTITLE))
        })
        r++
        rows.append(rowXml(r, 10.0) {})
        r++

        // Header Row (Row 4)
        rows.append(rowXml(r, 25.0) {
            append(strCell("A$r", "Date & Time", S_HEADER_LEFT))
            append(strCell("B$r", "Category", S_HEADER_LEFT))
            append(strCell("C$r", "Sub-category", S_HEADER_LEFT))
            append(strCell("D$r", "Type", S_HEADER_CENTER))
            append(strCell("E$r", "Paid By", S_HEADER_LEFT))
            append(strCell("F$r", "Split Among", S_HEADER_LEFT))
            append(strCell("G$r", "Amount (₹)", S_HEADER_RIGHT))
            append(strCell("H$r", "Note", S_HEADER_LEFT))
        })
        r++

        val dataStartRow = r
        var grandTotal = 0.0
        displayItems.forEachIndexed { idx, items ->
            val odd = idx % 2 == 1
            val first = items.first()
            val isShared = items.size > 1 || first.resolvedType == EXPENSE_TYPE_SHARED
            val isSplit = !isShared && first.resolvedType == EXPENSE_TYPE_SPLIT
            val totalAmount = if (isShared) items.sumOf { it.amount } else first.amount
            grandTotal += totalAmount

            val (typeLabel, typeStyle) = when {
                isShared -> "SHARED" to S_TAG_SHARED
                isSplit -> "SPLIT" to S_TAG_SPLIT
                else -> "SOLO" to S_TAG_SOLO
            }

            val paidByText = when {
                isShared -> items.groupBy { it.paidByMemberId }
                    .map { (id, list) -> "${memberNames[id] ?: "Unknown"} (₹${formatAmount(list.sumOf { it.amount })})" }
                    .joinToString(", ")
                isSplit -> first.resolvedPayers
                    .map { p ->
                        val name = memberNames[p.memberId] ?: "Unknown"
                        if (first.resolvedPayers.size > 1) "$name (₹${formatAmount(p.amount)})" else name
                    }
                    .joinToString(", ")
                else -> memberNames[first.paidByMemberId] ?: "Unknown"
            }

            val splitAmongText = if (isSplit && first.splitShares.isNotEmpty()) {
                first.splitShares.joinToString(", ") { share ->
                    "${memberNames[share.memberId] ?: "Unknown"} (₹${formatAmount(share.amount)})"
                }
            } else {
                "—"
            }

            val subcat = items.firstNotNullOfOrNull { it.subcategory?.takeIf { s -> s.isNotBlank() } } ?: "—"
            val note = items.firstNotNullOfOrNull { it.note.takeIf { n -> n.isNotBlank() } } ?: ""
            val dateText = ExpenseDateTime.formatForRow(first.date)

            val estLines = maxOf(
                1,
                (paidByText.length + 28) / 29,
                (splitAmongText.length + 28) / 29,
                (note.length + 30) / 31
            )
            val rowHeight = maxOf(21.0, 14.5 * estLines + 6.0)

            rows.append(rowXml(r, rowHeight) {
                append(strCell("A$r", dateText, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                append(strCell("B$r", first.category, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                append(strCell("C$r", subcat, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                append(strCell("D$r", typeLabel, typeStyle))
                append(strCell("E$r", paidByText, if (odd) S_WRAP_ODD else S_WRAP_EVEN))
                append(strCell("F$r", splitAmongText, if (odd) S_WRAP_ODD else S_WRAP_EVEN))
                append(numCell("G$r", totalAmount, if (odd) S_CURRENCY_ODD else S_CURRENCY_EVEN))
                append(strCell("H$r", note, if (odd) S_WRAP_ODD else S_WRAP_EVEN))
            })
            r++
        }

        val lastDataRow = r - 1
        val sumFormula = if (displayItems.isNotEmpty()) "SUM(G$dataStartRow:G$lastDataRow)" else "0"
        rows.append(rowXml(r, 24.0) {
            append(strCell("A$r", "Total (${displayItems.size} items)", S_TOTAL_LABEL))
            for (col in listOf("B", "C", "D", "E", "F")) append(emptyCell("$col$r", S_TOTAL_LABEL))
            append(formulaNumCell("G$r", sumFormula, grandTotal, S_TOTAL_CURRENCY))
            append(emptyCell("H$r", S_TOTAL_LABEL))
        })

        val autoFilterRef = "A4:H${maxOf(4, lastDataRow)}"
        sb.append(XML_HEADER)
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        sb.append("<sheetViews><sheetView workbookViewId=\"0\">")
        sb.append("<pane ySplit=\"4\" topLeftCell=\"A5\" activePane=\"bottomLeft\" state=\"frozen\"/>")
        sb.append("</sheetView></sheetViews>")
        sb.append("<sheetFormatPr defaultRowHeight=\"21\"/>")
        sb.append("<cols>")
        sb.append(colXml(1, 20.0))
        sb.append(colXml(2, 17.0))
        sb.append(colXml(3, 15.0))
        sb.append(colXml(4, 11.0))
        sb.append(colXml(5, 30.0))
        sb.append(colXml(6, 30.0))
        sb.append(colXml(7, 16.0))
        sb.append(colXml(8, 32.0))
        sb.append("</cols>")
        sb.append("<sheetData>").append(rows).append("</sheetData>")
        sb.append("<autoFilter ref=\"$autoFilterRef\"/>")
        sb.append("<mergeCells count=\"2\">")
        sb.append("<mergeCell ref=\"A1:H1\"/>")
        sb.append("<mergeCell ref=\"A2:H2\"/>")
        sb.append("</mergeCells>")
        sb.append("<pageMargins left=\"0.4\" right=\"0.4\" top=\"0.5\" bottom=\"0.5\" header=\"0.2\" footer=\"0.2\"/>")
        sb.append("<pageSetup orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
        sb.append("</worksheet>")
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // Sheet 3: Member Contributions Breakdown
    // -------------------------------------------------------------------------
    private fun buildContributionsSheet(
        groupName: String,
        displayItems: List<List<Expense>>,
        memberNames: Map<String, String>,
        generatedText: String
    ): String {
        val sb = StringBuilder()
        val rows = StringBuilder()

        var r = 1
        rows.append(rowXml(r, 32.0) {
            append(strCell("A$r", "$groupName — Member Contributions", S_BANNER))
            for (col in listOf("B", "C", "D", "E", "F", "G", "H")) append(emptyCell("$col$r", S_BANNER))
        })
        r++
        rows.append(rowXml(r, 20.0) {
            append(strCell("A$r", "Generated $generatedText  •  Detailed paid vs. share breakdown per member", S_SUBTITLE))
            for (col in listOf("B", "C", "D", "E", "F", "G", "H")) append(emptyCell("$col$r", S_SUBTITLE))
        })
        r++
        rows.append(rowXml(r, 10.0) {})
        r++

        rows.append(rowXml(r, 25.0) {
            append(strCell("A$r", "Date & Time", S_HEADER_LEFT))
            append(strCell("B$r", "Member", S_HEADER_LEFT))
            append(strCell("C$r", "Category", S_HEADER_LEFT))
            append(strCell("D$r", "Sub-category", S_HEADER_LEFT))
            append(strCell("E$r", "Type", S_HEADER_CENTER))
            append(strCell("F$r", "Paid (₹)", S_HEADER_RIGHT))
            append(strCell("G$r", "Share Owed (₹)", S_HEADER_RIGHT))
            append(strCell("H$r", "Net (₹)", S_HEADER_RIGHT))
        })
        r++

        data class DetailRow(
            val date: String,
            val member: String,
            val category: String,
            val subcat: String,
            val typeLabel: String,
            val typeStyle: Int,
            val paid: Double,
            val owed: Double
        )

        val entries = mutableListOf<DetailRow>()
        displayItems.forEach { items ->
            val first = items.first()
            val isShared = items.size > 1 || first.resolvedType == EXPENSE_TYPE_SHARED
            val isSplit = !isShared && first.resolvedType == EXPENSE_TYPE_SPLIT
            val dateText = ExpenseDateTime.formatForRow(first.date)
            val subcat = items.firstNotNullOfOrNull { it.subcategory?.takeIf { s -> s.isNotBlank() } } ?: "—"

            when {
                isShared -> {
                    items.groupBy { it.paidByMemberId }.forEach { (id, list) ->
                        val paid = list.sumOf { it.amount }
                        entries += DetailRow(
                            date = dateText,
                            member = memberNames[id] ?: "Unknown",
                            category = first.category,
                            subcat = subcat,
                            typeLabel = "SHARED",
                            typeStyle = S_TAG_SHARED,
                            paid = paid,
                            owed = 0.0
                        )
                    }
                }
                isSplit -> {
                    val paidMap = first.resolvedPayers.groupBy { it.memberId }
                        .mapValues { it.value.sumOf { p -> p.amount } }
                    val owedMap = first.splitShares.groupBy { it.memberId }
                        .mapValues { it.value.sumOf { s -> s.amount } }
                    val ids = (paidMap.keys + owedMap.keys).distinct()
                    ids.forEach { id ->
                        entries += DetailRow(
                            date = dateText,
                            member = memberNames[id] ?: "Unknown",
                            category = first.category,
                            subcat = subcat,
                            typeLabel = "SPLIT",
                            typeStyle = S_TAG_SPLIT,
                            paid = paidMap[id] ?: 0.0,
                            owed = owedMap[id] ?: 0.0
                        )
                    }
                }
                else -> {
                    entries += DetailRow(
                        date = dateText,
                        member = memberNames[first.paidByMemberId] ?: "Unknown",
                        category = first.category,
                        subcat = subcat,
                        typeLabel = "SOLO",
                        typeStyle = S_TAG_SOLO,
                        paid = first.amount,
                        owed = 0.0
                    )
                }
            }
        }

        val dataStartRow = r
        var totalPaid = 0.0
        var totalOwed = 0.0
        var totalNet = 0.0
        entries.forEachIndexed { idx, e ->
            val odd = idx % 2 == 1
            val isSplit = e.typeLabel == "SPLIT"
            val net = if (isSplit) e.paid - e.owed else 0.0
            totalPaid += e.paid
            totalOwed += e.owed
            totalNet += net

            val netStyle = when {
                !isSplit || abs(net) <= 0.009 -> if (odd) S_CURRENCY_ODD else S_CURRENCY_EVEN
                net > 0.0 -> if (odd) S_NET_ODD_POS else S_NET_EVEN_POS
                else -> if (odd) S_NET_ODD_NEG else S_NET_EVEN_NEG
            }

            rows.append(rowXml(r, 21.0) {
                append(strCell("A$r", e.date, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                append(strCell("B$r", e.member, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                append(strCell("C$r", e.category, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                append(strCell("D$r", e.subcat, if (odd) S_TEXT_ODD else S_TEXT_EVEN))
                append(strCell("E$r", e.typeLabel, e.typeStyle))
                append(numCell("F$r", e.paid, if (odd) S_CURRENCY_ODD else S_CURRENCY_EVEN))
                append(numCell("G$r", e.owed, if (odd) S_CURRENCY_ODD else S_CURRENCY_EVEN))
                if (isSplit) {
                    append(formulaNumCell("H$r", "F$r-G$r", net, netStyle))
                } else {
                    append(numCell("H$r", 0.0, netStyle))
                }
            })
            r++
        }

        val lastDataRow = r - 1
        rows.append(rowXml(r, 24.0) {
            append(strCell("A$r", "Total", S_TOTAL_LABEL))
            for (col in listOf("B", "C", "D", "E")) append(emptyCell("$col$r", S_TOTAL_LABEL))
            append(
                formulaNumCell(
                    "F$r",
                    if (entries.isNotEmpty()) "SUM(F$dataStartRow:F$lastDataRow)" else "0",
                    totalPaid,
                    S_TOTAL_CURRENCY
                )
            )
            append(
                formulaNumCell(
                    "G$r",
                    if (entries.isNotEmpty()) "SUM(G$dataStartRow:G$lastDataRow)" else "0",
                    totalOwed,
                    S_TOTAL_CURRENCY
                )
            )
            append(
                formulaNumCell(
                    "H$r",
                    if (entries.isNotEmpty()) "SUM(H$dataStartRow:H$lastDataRow)" else "0",
                    totalNet,
                    S_TOTAL_SIGNED_CURRENCY
                )
            )
        })

        sb.append(XML_HEADER)
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        sb.append("<sheetViews><sheetView workbookViewId=\"0\">")
        sb.append("<pane ySplit=\"4\" topLeftCell=\"A5\" activePane=\"bottomLeft\" state=\"frozen\"/>")
        sb.append("</sheetView></sheetViews>")
        sb.append("<sheetFormatPr defaultRowHeight=\"21\"/>")
        sb.append("<cols>")
        sb.append(colXml(1, 20.0))
        sb.append(colXml(2, 20.0))
        sb.append(colXml(3, 17.0))
        sb.append(colXml(4, 15.0))
        sb.append(colXml(5, 11.0))
        sb.append(colXml(6, 15.0))
        sb.append(colXml(7, 16.0))
        sb.append(colXml(8, 15.0))
        sb.append("</cols>")
        sb.append("<sheetData>").append(rows).append("</sheetData>")
        sb.append("<autoFilter ref=\"A4:H${maxOf(4, lastDataRow)}\"/>")
        sb.append("<mergeCells count=\"2\">")
        sb.append("<mergeCell ref=\"A1:H1\"/>")
        sb.append("<mergeCell ref=\"A2:H2\"/>")
        sb.append("</mergeCells>")
        sb.append("<pageMargins left=\"0.4\" right=\"0.4\" top=\"0.5\" bottom=\"0.5\" header=\"0.2\" footer=\"0.2\"/>")
        sb.append("<pageSetup orientation=\"landscape\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
        sb.append("</worksheet>")
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // OOXML Package & Styles
    // -------------------------------------------------------------------------
    private const val XML_HEADER = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"

    private fun contentTypesXml(includeContributions: Boolean): String = buildString {
        append(XML_HEADER)
        append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
        append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
        append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
        append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
        append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
        append("<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
        append("<Override PartName=\"/xl/worksheets/sheet2.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
        if (includeContributions) {
            append("<Override PartName=\"/xl/worksheets/sheet3.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
        }
        append("</Types>")
    }

    private fun rootRelsXml(): String = XML_HEADER +
        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
        "</Relationships>"

    private fun workbookXml(includeContributions: Boolean): String = buildString {
        append(XML_HEADER)
        append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
        append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">")
        append("<sheets>")
        append("<sheet name=\"Summary\" sheetId=\"1\" r:id=\"rId1\"/>")
        append("<sheet name=\"Expenses\" sheetId=\"2\" r:id=\"rId2\"/>")
        if (includeContributions) {
            append("<sheet name=\"Contributions\" sheetId=\"3\" r:id=\"rId3\"/>")
        }
        append("</sheets>")
        append("</workbook>")
    }

    private fun workbookRelsXml(includeContributions: Boolean): String = buildString {
        append(XML_HEADER)
        append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        append("<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>")
        append("<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet2.xml\"/>")
        val stylesId = if (includeContributions) {
            append("<Relationship Id=\"rId3\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet3.xml\"/>")
            "rId4"
        } else {
            "rId3"
        }
        append("<Relationship Id=\"$stylesId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
        append("</Relationships>")
    }

    private fun stylesXml(): String = buildString {
        append(XML_HEADER)
        append("<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")

        // Number formats
        append("<numFmts count=\"3\">")
        append("<numFmt numFmtId=\"164\" formatCode=\"&quot;₹&quot;#,##0.00\"/>")
        append("<numFmt numFmtId=\"165\" formatCode=\"0.0%\"/>")
        append("<numFmt numFmtId=\"166\" formatCode=\"+&quot;₹&quot;#,##0.00;-&quot;₹&quot;#,##0.00;&quot;₹&quot;0.00\"/>")
        append("</numFmts>")

        // Fonts
        // 0: body ink
        // 1: banner white bold 16pt
        // 2: subtitle green italic 10pt
        // 3: section header dark green bold 12pt
        // 4: table header white bold 10pt
        // 5: total dark green bold 10pt
        // 6: KPI label muted bold 9pt
        // 7: KPI value dark green bold 14pt
        // 8: tag SOLO blue bold 9pt
        // 9: tag SHARED green bold 9pt
        // 10: tag SPLIT purple bold 9pt
        // 11: owe red bold 10pt
        // 12: gets-back green bold 10pt
        // 13: settled muted 10pt
        append("<fonts count=\"14\">")
        append(fontXml(10, "FF202F2B", bold = false))
        append(fontXml(16, "FFFFFFFF", bold = true))
        append(fontXml(10, "FF285C49", bold = false, italic = true))
        append(fontXml(12, "FF285C49", bold = true))
        append(fontXml(10, "FFFFFFFF", bold = true))
        append(fontXml(10, "FF1F4B3B", bold = true))
        append(fontXml(9, "FF6F7E78", bold = true))
        append(fontXml(14, "FF285C49", bold = true))
        append(fontXml(9, "FF2F6690", bold = true))
        append(fontXml(9, "FF285C49", bold = true))
        append(fontXml(9, "FF6B4C9A", bold = true))
        append(fontXml(10, "FFB03139", bold = true))
        append(fontXml(10, "FF285C49", bold = true))
        append(fontXml(10, "FF6F7E78", bold = false))
        append("</fonts>")

        // Fills (0 and 1 MUST be none & gray125)
        // 2: forest green #285C49
        // 3: soft mint #E7F0EA
        // 4: header green #336B56
        // 5: zebra odd #F6F8F6
        // 6: white #FFFFFF
        // 7: KPI card #F4F7F4
        // 8: SOLO blue #E6F0F7
        // 9: SHARED green #E3F1EA
        // 10: SPLIT purple #F1EAF8
        // 11: owe soft red #FDF0F0
        append("<fills count=\"12\">")
        append("<fill><patternFill patternType=\"none\"/></fill>")
        append("<fill><patternFill patternType=\"gray125\"/></fill>")
        append(solidFillXml("FF285C49"))
        append(solidFillXml("FFE7F0EA"))
        append(solidFillXml("FF336B56"))
        append(solidFillXml("FFF6F8F6"))
        append(solidFillXml("FFFFFFFF"))
        append(solidFillXml("FFF4F7F4"))
        append(solidFillXml("FFE6F0F7"))
        append(solidFillXml("FFE3F1EA"))
        append(solidFillXml("FFF1EAF8"))
        append(solidFillXml("FFFDF0F0"))
        append("</fills>")

        // Borders
        // 0: none
        // 1: thin soft cell border #DCE4DF
        // 2: total row (top medium #285C49, bottom thin #285C49)
        // 3: section underline (bottom medium #285C49)
        // 4: KPI top label (left/right/top thin #CBE0D3)
        // 5: KPI bottom value (left/right/bottom thin #CBE0D3)
        append("<borders count=\"6\">")
        append("<border><left/><right/><top/><bottom/><diagonal/></border>")
        append("<border>")
        append("<left style=\"thin\"><color rgb=\"FFDCE4DF\"/></left>")
        append("<right style=\"thin\"><color rgb=\"FFDCE4DF\"/></right>")
        append("<top style=\"thin\"><color rgb=\"FFDCE4DF\"/></top>")
        append("<bottom style=\"thin\"><color rgb=\"FFDCE4DF\"/></bottom>")
        append("<diagonal/></border>")
        append("<border>")
        append("<left style=\"thin\"><color rgb=\"FFDCE4DF\"/></left>")
        append("<right style=\"thin\"><color rgb=\"FFDCE4DF\"/></right>")
        append("<top style=\"medium\"><color rgb=\"FF285C49\"/></top>")
        append("<bottom style=\"thin\"><color rgb=\"FF285C49\"/></bottom>")
        append("<diagonal/></border>")
        append("<border><left/><right/><top/><bottom style=\"medium\"><color rgb=\"FF285C49\"/></bottom><diagonal/></border>")
        append("<border>")
        append("<left style=\"thin\"><color rgb=\"FFCBE0D3\"/></left>")
        append("<right style=\"thin\"><color rgb=\"FFCBE0D3\"/></right>")
        append("<top style=\"thin\"><color rgb=\"FFCBE0D3\"/></top>")
        append("<bottom/><diagonal/></border>")
        append("<border>")
        append("<left style=\"thin\"><color rgb=\"FFCBE0D3\"/></left>")
        append("<right style=\"thin\"><color rgb=\"FFCBE0D3\"/></right>")
        append("<top/><bottom style=\"medium\"><color rgb=\"FF285C49\"/></bottom>")
        append("<diagonal/></border>")
        append("</borders>")

        append("<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>")

        // cellXfs — indices match S_* constants exactly
        append("<cellXfs count=\"39\">")
        append(xfXml(0, 0, 0, 0, "left"))                               // 0 DEFAULT
        append(xfXml(0, 1, 2, 0, "left", indent = 1))                   // 1 BANNER
        append(xfXml(0, 2, 3, 0, "left", indent = 1))                   // 2 SUBTITLE
        append(xfXml(0, 3, 0, 3, "left"))                               // 3 SECTION
        append(xfXml(0, 4, 4, 1, "left"))                               // 4 HEADER_LEFT
        append(xfXml(0, 4, 4, 1, "center"))                             // 5 HEADER_CENTER
        append(xfXml(0, 4, 4, 1, "right"))                              // 6 HEADER_RIGHT
        append(xfXml(0, 0, 6, 1, "left"))                               // 7 TEXT_EVEN
        append(xfXml(0, 0, 5, 1, "left"))                               // 8 TEXT_ODD
        append(xfXml(0, 0, 6, 1, "center"))                             // 9 TEXT_CENTER_EVEN
        append(xfXml(0, 0, 5, 1, "center"))                             // 10 TEXT_CENTER_ODD
        append(xfXml(0, 0, 6, 1, "left", wrap = true))                  // 11 WRAP_EVEN
        append(xfXml(0, 0, 5, 1, "left", wrap = true))                  // 12 WRAP_ODD
        append(xfXml(164, 0, 6, 1, "right"))                            // 13 CURRENCY_EVEN
        append(xfXml(164, 0, 5, 1, "right"))                            // 14 CURRENCY_ODD
        append(xfXml(165, 0, 6, 1, "right"))                            // 15 PERCENT_EVEN
        append(xfXml(165, 0, 5, 1, "right"))                            // 16 PERCENT_ODD
        append(xfXml(0, 5, 3, 2, "left"))                               // 17 TOTAL_LABEL
        append(xfXml(164, 5, 3, 2, "right"))                            // 18 TOTAL_CURRENCY
        append(xfXml(165, 5, 3, 2, "right"))                            // 19 TOTAL_PERCENT
        append(xfXml(0, 6, 7, 4, "center"))                             // 20 KPI_LABEL
        append(xfXml(164, 7, 7, 5, "center"))                           // 21 KPI_CURRENCY
        append(xfXml(0, 7, 7, 5, "center"))                             // 22 KPI_COUNT
        append(xfXml(0, 8, 8, 1, "center"))                             // 23 TAG_SOLO
        append(xfXml(0, 9, 9, 1, "center"))                             // 24 TAG_SHARED
        append(xfXml(0, 10, 10, 1, "center"))                           // 25 TAG_SPLIT
        append(xfXml(0, 11, 6, 1, "center"))                            // 26 OWE_TEXT_EVEN
        append(xfXml(0, 11, 5, 1, "center"))                            // 27 OWE_TEXT_ODD
        append(xfXml(0, 12, 6, 1, "center"))                            // 28 GET_TEXT_EVEN
        append(xfXml(0, 12, 5, 1, "center"))                            // 29 GET_TEXT_ODD
        append(xfXml(0, 13, 6, 1, "center"))                            // 30 SETTLED_EVEN
        append(xfXml(0, 13, 5, 1, "center"))                            // 31 SETTLED_ODD
        append(xfXml(164, 11, 11, 1, "right"))                          // 32 OWE_CURRENCY
        append(xfXml(164, 12, 9, 1, "right"))                           // 33 GET_CURRENCY
        append(xfXml(166, 12, 6, 1, "right"))                           // 34 NET_EVEN_POS
        append(xfXml(166, 11, 6, 1, "right"))                           // 35 NET_EVEN_NEG
        append(xfXml(166, 12, 5, 1, "right"))                           // 36 NET_ODD_POS
        append(xfXml(166, 11, 5, 1, "right"))                           // 37 NET_ODD_NEG
        append(xfXml(166, 5, 3, 2, "right"))                            // 38 TOTAL_SIGNED_CURRENCY
        append("</cellXfs>")

        append("<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>")
        append("</styleSheet>")
    }

    private fun fontXml(sizePt: Int, colorArgb: String, bold: Boolean, italic: Boolean = false): String = buildString {
        append("<font>")
        if (bold) append("<b/>")
        if (italic) append("<i/>")
        append("<sz val=\"$sizePt\"/>")
        append("<color rgb=\"$colorArgb\"/>")
        append("<name val=\"Calibri\"/>")
        append("</font>")
    }

    private fun solidFillXml(colorArgb: String): String =
        "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"$colorArgb\"/><bgColor indexed=\"64\"/></patternFill></fill>"

    private fun xfXml(
        numFmtId: Int,
        fontId: Int,
        fillId: Int,
        borderId: Int,
        hAlign: String,
        wrap: Boolean = false,
        indent: Int = 0
    ): String = buildString {
        append("<xf numFmtId=\"$numFmtId\" fontId=\"$fontId\" fillId=\"$fillId\" borderId=\"$borderId\" xfId=\"0\"")
        if (numFmtId != 0) append(" applyNumberFormat=\"1\"")
        append(" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\">")
        append("<alignment horizontal=\"$hAlign\" vertical=\"center\"")
        if (wrap) append(" wrapText=\"1\"")
        if (indent > 0) append(" indent=\"$indent\"")
        append("/>")
        append("</xf>")
    }

    private fun colXml(index: Int, width: Double): String =
        "<col min=\"$index\" max=\"$index\" width=\"$width\" customWidth=\"1\"/>"

    private inline fun rowXml(index: Int, heightPt: Double, body: StringBuilder.() -> Unit): String {
        val sb = StringBuilder()
        sb.append("<row r=\"$index\" ht=\"$heightPt\" customHeight=\"1\">")
        sb.body()
        sb.append("</row>")
        return sb.toString()
    }

    private fun strCell(ref: String, value: String, style: Int): String =
        "<c r=\"$ref\" s=\"$style\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${escapeXml(value)}</t></is></c>"

    private fun emptyCell(ref: String, style: Int): String =
        "<c r=\"$ref\" s=\"$style\"/>"

    private fun numCell(ref: String, value: Double, style: Int): String =
        "<c r=\"$ref\" s=\"$style\"><v>${formatNum(value)}</v></c>"

    private fun formulaNumCell(ref: String, formula: String, cachedValue: Double, style: Int): String =
        "<c r=\"$ref\" s=\"$style\"><f>$formula</f><v>${formatNum(cachedValue)}</v></c>"

    private fun formatNum(value: Double): String {
        val clean = if (abs(value) < 0.00001) 0.0 else value
        return String.format(Locale.US, "%.2f", clean)
    }

    private fun formatAmount(amount: Double): String =
        String.format(Locale.getDefault(), "%,.2f", amount)

    private fun formatRatioShort(value: Double): String =
        if (value % 1.0 == 0.0) String.format(Locale.US, "%.0f", value)
        else String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')

    private fun escapeXml(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    val code = ch.code
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }
}
