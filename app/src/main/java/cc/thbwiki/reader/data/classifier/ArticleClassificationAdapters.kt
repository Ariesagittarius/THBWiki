package cc.thbwiki.reader.data.classifier

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiNamespace
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.repository.LoadedArticle
import cc.thbwiki.reader.domain.classifier.ArticleClassificationInput
import cc.thbwiki.reader.domain.classifier.ArticleClassificationResult
import cc.thbwiki.reader.domain.classifier.WikiArticleClassifier

/**
 * Adapters bridging THBWiki data models ([LoadedArticle], [WikiPageSummary]) into the
 * pure domain [WikiArticleClassifier].
 */
object ArticleClassificationAdapters {

    fun classifyArticle(
        article: LoadedArticle,
        isAudioFile: Boolean = false
    ): ArticleClassificationResult {
        val summary = article.summary
        val effectiveNsId = when {
            article.namespace != WikiNamespace.OTHER && article.namespace != WikiNamespace.MAIN ->
                article.namespace.id
            summary.namespace != 0 ->
                summary.namespace
            else ->
                WikiNamespaceMapper.resolveNamespaceId(summary.title)
        }
        val hasFlowBlock = article.leadBlocks.any { it is WikiBlock.FlowDiscussion } ||
            article.parsedSections.any { sec -> sec.blocks.any { it is WikiBlock.FlowDiscussion } }
        val hasDisambigBlock = article.leadBlocks.any { it is WikiBlock.DisambiguationPage }
        val isTalk = article.isEmptyTalkPage ||
            WikiNamespaceMapper.isTalkNamespace(summary.namespace) ||
            WikiNamespaceMapper.isTalkNamespace(effectiveNsId) ||
            WikiNamespaceMapper.isTalkTitle(summary.title)

        val smwKeys = article.smwProperties
            .map { it.key.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        val smwMap = article.smwProperties
            .filter { it.key.isNotBlank() }
            .associate { it.key.trim() to it.values }

        val input = ArticleClassificationInput(
            title = summary.title,
            displayTitle = summary.displayTitle,
            namespaceId = effectiveNsId,
            categories = summary.categories,
            hiddenCategories = summary.hiddenCategories,
            smwPropertyKeys = smwKeys,
            smwProperties = smwMap,
            description = summary.description,
            isAudioFile = isAudioFile ||
                isAudioFilePath(summary.title) ||
                isAudioFilePath(summary.originalImageUrl) ||
                isAudioFilePath(summary.thumbnailUrl),
            hasLyricsDoc = article.lyricsDoc != null,
            hasDialogueDoc = article.dialogueDoc != null,
            hasOmakeDoc = article.omakeDoc != null,
            isSiteDiscussionBoard = WikiNamespaceMapper.isSiteDiscussionBoard(summary.title),
            isFlowDiscussion = hasFlowBlock,
            isTalkPage = isTalk,
            hasDisambiguationBlock = hasDisambigBlock
        )
        return WikiArticleClassifier.classify(input)
    }

    fun classifySummary(summary: WikiPageSummary): ArticleClassificationResult {
        val effectiveNsId = if (summary.namespace != 0) {
            summary.namespace
        } else {
            WikiNamespaceMapper.resolveNamespaceId(summary.title)
        }
        val isTalk = WikiNamespaceMapper.isTalkNamespace(effectiveNsId) ||
            WikiNamespaceMapper.isTalkTitle(summary.title)

        val input = ArticleClassificationInput(
            title = summary.title,
            displayTitle = summary.displayTitle,
            namespaceId = effectiveNsId,
            categories = summary.categories,
            hiddenCategories = summary.hiddenCategories,
            description = summary.description,
            isAudioFile = isAudioFilePath(summary.title) ||
                isAudioFilePath(summary.originalImageUrl) ||
                isAudioFilePath(summary.thumbnailUrl),
            isSiteDiscussionBoard = WikiNamespaceMapper.isSiteDiscussionBoard(summary.title),
            isTalkPage = isTalk
        )
        return WikiArticleClassifier.classify(input)
    }

    fun isAudioFilePath(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val lower = text.substringBefore("?").trim().lowercase()
        return lower.endsWith(".mp3") ||
            lower.endsWith(".ogg") ||
            lower.endsWith(".wav") ||
            lower.endsWith(".m4a") ||
            lower.endsWith(".flac") ||
            lower.endsWith(".aac") ||
            lower.endsWith(".opus") ||
            lower.endsWith(".mid") ||
            lower.endsWith(".midi")
    }
}
