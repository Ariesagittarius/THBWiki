package cc.thbwiki.reader.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmwQuerySpecTest {

    @Test
    fun compilesEqualsContainsRangeAndExistsClauses() {
        val spec = SmwQuerySpec(
            baseConditions = listOf(
                SmwFilterCondition(property = "专辑名称", operator = SmwOperator.EXISTS)
            ),
            userConditions = listOf(
                SmwFilterCondition(property = "专辑风格", operator = SmwOperator.EQUALS, value = "Rock"),
                SmwFilterCondition(property = "发售年份", operator = SmwOperator.GTE, value = "2024"),
                SmwFilterCondition(property = "出品方", operator = SmwOperator.CONTAINS, value = "幽闭")
            ),
            printouts = listOf("专辑名称", "发售日期"),
            sortProperty = "发售日期",
            sortDesc = true,
            limit = 20,
            offset = 0
        )

        val query = spec.toAskQueryString()
        assertTrue(query.startsWith("[[专辑名称::+]][[专辑风格::Rock]][[发售年份::>=2024]][[出品方::~*幽闭*]]"))
        assertTrue(query.contains("|?专辑名称|?发售日期|?专辑风格|?发售年份|?出品方"))
        assertTrue(query.contains("|limit=20|sort=发售日期|order=desc"))
    }

    @Test
    fun deduplicatesBaseExistsWhenUserConstrainsSameProperty() {
        val spec = SmwQuerySpec(
            baseConditions = listOf(
                SmwFilterCondition(property = "角色中文名", operator = SmwOperator.EXISTS)
            ),
            userConditions = listOf(
                SmwFilterCondition(property = "角色中文名", operator = SmwOperator.CONTAINS, value = "灵梦")
            ),
            printouts = listOf("角色中文名"),
            limit = 10,
            offset = 20
        )

        val query = spec.toAskQueryString()
        assertEquals("[[角色中文名::~*灵梦*]]|?角色中文名|limit=10|offset=20", query)
    }

    @Test
    fun returnsEmptyStringWhenNoValidConditions() {
        val spec = SmwQuerySpec(
            userConditions = listOf(
                SmwFilterCondition(property = "专辑风格", operator = SmwOperator.EQUALS, value = "   ")
            )
        )
        assertEquals("", spec.toAskQueryString())
    }

    @Test
    fun compilesMultiValueOrAndContainsClauses() {
        val spec = SmwQuerySpec(
            userConditions = listOf(
                SmwFilterCondition(
                    property = "专辑风格",
                    operator = SmwOperator.EQUALS,
                    values = listOf("Rock", "Eurobeat", "Trance")
                ),
                SmwFilterCondition(
                    property = "出品方",
                    operator = SmwOperator.CONTAINS,
                    values = listOf("幽闭", "森罗")
                )
            ),
            limit = 20
        )
        val query = spec.toAskQueryString()
        assertTrue(query.startsWith("[[专辑风格::Rock||Eurobeat||Trance]][[出品方::~*幽闭*||~*森罗*]]"))
    }
}
