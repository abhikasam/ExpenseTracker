package com.example.expensetracker

internal val expenseCategories = listOf(
    "Food",
    "Transport",
    "Shopping",
    "Bills",
    "Health",
    "Entertainment",
    "Other"
)

data class ExpenseGroup(
    val id: String,
    val name: String,
    val expenseCount: Int,
    val monthlyTotal: Double,
    val isPersonal: Boolean = false,
    val isMultiFamily: Boolean = false,
    val ownerUid: String = "",
    val ownerEmail: String? = null,
    val memberCount: Int = 0,
    val memberEmails: List<String> = emptyList(),
    val pendingInviteEmails: List<String> = emptyList(),
    val declinedInviteEmails: List<String> = emptyList(),
    val activityViewerEmails: List<String> = emptyList(),
    val createdAtMillis: Long = 0L,
    val thisMonthTotal: Double = 0.0,
    val thisMonthExpenseCount: Int = 0,
    val lastExpenseDate: String? = null
)

data class GroupFamily(
    val id: String,
    val groupId: String,
    val name: String,
    val customRatio: Double? = null,
    val createdAtMillis: Long = 0L
)

data class GroupMember(
    val id: String,
    val groupId: String,
    val name: String,
    val email: String?,
    val phone: String? = null,
    val familyId: String? = null,
    val family: String? = null,
    val splitRatio: Double = 1.0,
    val includeInFamilySplit: Boolean = true,
    val hasOwnerNickname: Boolean = false,
    val contribution: Double,
    val userUid: String? = null,
    val createdAtMillis: Long = 0L
)

const val EXPENSE_TYPE_INDIVIDUAL = "individual"
const val EXPENSE_TYPE_SHARED = "shared"
const val EXPENSE_TYPE_SPLIT = "split"

data class SplitShare(
    val memberId: String,
    val amount: Double
)

data class EditHistoryEntry(
    val timestampMillis: Long,
    val actorUid: String?,
    val actorName: String?,
    val changes: List<String>
)

data class AppNotification(
    val id: String,
    val type: String,
    val title: String,
    val body: String,
    val groupId: String = "",
    val groupName: String = "",
    val expenseId: String = "",
    val splitId: String = "",
    val isRead: Boolean = false,
    val createdAtMillis: Long = 0L
)

data class Expense(
    val id: String,
    val groupId: String,
    val paidByMemberId: String,
    val amount: Double,
    val category: String,
    val note: String,
    val date: String,
    val paidByUserUid: String? = null,
    val splitId: String? = null,
    val subcategory: String? = null,
    val expenseType: String? = null,
    val splitShares: List<SplitShare> = emptyList(),
    val splitPayers: List<SplitShare> = emptyList(),
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
    val createdByUid: String? = null,
    val createdByName: String? = null,
    val updatedByUid: String? = null,
    val updatedByName: String? = null,
    val editCount: Int = 0,
    val lastEditChanges: List<String> = emptyList(),
    val isSettlement: Boolean = false,
    val paymentMethod: String? = null
) {
    val wasEdited: Boolean
        get() = editCount > 0 || (updatedAtMillis > 0L && createdAtMillis > 0L && updatedAtMillis - createdAtMillis > 2000L)

    val resolvedType: String
        get() = when {
            expenseType == EXPENSE_TYPE_SPLIT -> EXPENSE_TYPE_SPLIT
            expenseType == EXPENSE_TYPE_SHARED -> EXPENSE_TYPE_SHARED
            expenseType == EXPENSE_TYPE_INDIVIDUAL -> EXPENSE_TYPE_INDIVIDUAL
            !splitId.isNullOrBlank() -> EXPENSE_TYPE_SHARED
            else -> EXPENSE_TYPE_INDIVIDUAL
        }

    val resolvedPayers: List<SplitShare>
        get() = if (resolvedType == EXPENSE_TYPE_SPLIT && splitPayers.isNotEmpty()) {
            splitPayers
        } else {
            listOf(SplitShare(paidByMemberId, amount))
        }
}

data class GroupDetails(
    val group: ExpenseGroup,
    val members: List<GroupMember>,
    val expenses: List<Expense>,
    val families: List<GroupFamily> = emptyList()
)

internal object MultiFamilyHelper {
    const val FAMILY_TARGET_PREFIX = "family:"

    fun familyTargetId(familyId: String): String = "$FAMILY_TARGET_PREFIX$familyId"

    fun isFamilyTargetId(id: String): Boolean = id.startsWith(FAMILY_TARGET_PREFIX)

    data class FamilyBucket(
        val key: String,
        val name: String,
        val family: GroupFamily?,
        val members: List<GroupMember>,
        val effectiveRatio: Double,
        val isCustomRatio: Boolean
    )

    fun effectiveRatio(family: GroupFamily?, memberCount: Int, fallbackMemberRatioSum: Double? = null): Double {
        family?.customRatio?.takeIf { it > 0.0 }?.let { return it }
        if (family == null && fallbackMemberRatioSum != null && fallbackMemberRatioSum > 0.0) {
            return fallbackMemberRatioSum
        }
        return memberCount.coerceAtLeast(1).toDouble()
    }

    fun formatRatioShort(value: Double): String =
        if (value % 1.0 == 0.0) String.format(java.util.Locale.US, "%.0f", value)
        else String.format(java.util.Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')

    fun buildFamilyBuckets(
        families: List<GroupFamily>,
        members: List<GroupMember>,
        includeEmptyFamilies: Boolean = true
    ): List<FamilyBucket> {
        val familyById = families.associateBy { it.id }
        val membersByBucket = linkedMapOf<String, MutableList<GroupMember>>()
        val familyObjByBucket = linkedMapOf<String, GroupFamily?>()
        val nameByBucket = linkedMapOf<String, String>()

        if (includeEmptyFamilies) {
            families.forEach { fam ->
                membersByBucket[fam.id] = mutableListOf()
                familyObjByBucket[fam.id] = fam
                nameByBucket[fam.id] = fam.name
            }
        }

        members.forEach { member ->
            val matchedFam = member.familyId?.let { familyById[it] }
                ?: member.family?.takeIf { it.isNotBlank() }?.let { famName ->
                    families.firstOrNull { it.name.equals(famName.trim(), ignoreCase = true) }
                }
            val key: String
            val name: String
            if (matchedFam != null) {
                key = matchedFam.id
                name = matchedFam.name
            } else if (!member.family.isNullOrBlank()) {
                val trimmed = member.family.trim()
                key = "legacy_${trimmed.lowercase(java.util.Locale.ROOT)}"
                name = trimmed
            } else {
                key = "unassigned_${member.id}"
                name = member.name
            }
            membersByBucket.getOrPut(key) { mutableListOf() }.add(member)
            familyObjByBucket.putIfAbsent(key, matchedFam)
            nameByBucket.putIfAbsent(key, name)
        }

        return membersByBucket.map { (key, famMembers) ->
            val famObj = familyObjByBucket[key]
            val fallbackSum = if (famObj == null && famMembers.any { kotlin.math.abs(it.splitRatio - 1.0) > 0.001 }) {
                famMembers.sumOf { it.splitRatio }
            } else null
            FamilyBucket(
                key = key,
                name = nameByBucket[key] ?: key,
                family = famObj,
                members = famMembers,
                effectiveRatio = effectiveRatio(famObj, famMembers.size, fallbackSum),
                isCustomRatio = famObj?.customRatio?.let { it > 0.0 } == true
            )
        }
    }

    fun allocateFamilyTargetRatioPaise(
        total: Double,
        familyShares: List<Pair<List<String>, Double>>
    ): Map<String, Double> {
        val active = familyShares.filter { it.first.isNotEmpty() && it.second > 0.0 }
        if (active.isEmpty() || total <= 0.0) return emptyMap()
        val totalPaise = kotlin.math.round(total * 100.0).toLong()
        val ratioSum = active.sumOf { it.second }.coerceAtLeast(0.00001)
        val result = linkedMapOf<String, Double>()
        var allocatedGroupPaise = 0L
        active.forEachIndexed { famIdx, (targetIds, ratio) ->
            val famPaise = if (famIdx == active.lastIndex) {
                (totalPaise - allocatedGroupPaise).coerceAtLeast(0L)
            } else {
                kotlin.math.round((totalPaise * ratio) / ratioSum).toLong()
            }
            allocatedGroupPaise += famPaise
            val base = famPaise / targetIds.size
            var rem = famPaise % targetIds.size
            targetIds.forEach { targetId ->
                val p = base + if (rem > 0L) {
                    rem -= 1L
                    1L
                } else 0L
                result[targetId] = p / 100.0
            }
        }
        return result
    }

    /**
     * Splits [total] across families proportionally by each family's ratio, and
     * strictly equally (1:1:1...) among participating members inside each family.
     */
    fun allocateFamilyRatioPaise(
        total: Double,
        familyShares: List<Pair<List<GroupMember>, Double>>
    ): Map<String, Double> =
        allocateFamilyTargetRatioPaise(
            total = total,
            familyShares = familyShares.map { (members, ratio) -> members.map { it.id } to ratio }
        )
}
