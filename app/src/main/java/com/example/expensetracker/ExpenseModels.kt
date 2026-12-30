package com.example.expensetracker

internal val expenseCategories = listOf(
    "Food",
    "Transport",
    "Shopping",
    "Bills",
    "Health",
    "Entertainment",
    "Home Utilities",
    "Other"
)

data class ExpenseGroup(
    val id: String,
    val name: String,
    val expenseCount: Int,
    val monthlyTotal: Double,
    val isPersonal: Boolean = false,
    val ownerUid: String = "",
    val memberEmails: List<String> = emptyList(),
    val createdAtMillis: Long = 0L
)

data class GroupMember(
    val id: String,
    val groupId: String,
    val name: String,
    val email: String?,
    val phone: String? = null,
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
    val createdAtMillis: Long = 0L
) {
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
    val expenses: List<Expense>
)
