package space.kscience.snark.pdf

import space.kscience.dataforge.misc.DfType
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.ResearchPackage
import java.nio.file.Path

// LLM generated code: the PDF export API of R0-08 T2

/** [READER] is the PDF for readers; [ARCHIVE] is PDF/A-2b for archives (not available in R0, decision D1). */
public enum class PdfVariant { READER, ARCHIVE }

/**
 * What to export: the [document] rendered for export, its package and the journal profile that gives the print
 * styles and the labels of the title block.
 */
public class PdfRequest(
    public val document: ResolvedDocument,
    public val pkg: ResearchPackage,
    public val profile: JournalProfile,
    public val variant: PdfVariant = PdfVariant.READER,
)

/**
 * An engine that turns the print HTML of a request into a PDF. It is an external process; a context plugin
 * provides it as content of type [DF_TYPE].
 */
@DfType(PdfExporter.DF_TYPE)
public interface PdfExporter {
    /** Engine and version, for example `chromium-157`; a part of the build manifest. */
    public val id: String

    public fun supports(variant: PdfVariant): Boolean

    /** Writes the PDF of [request] to [target]; problems are reported as `pdf.*` diagnostics. */
    public suspend fun export(request: PdfRequest, target: Path): List<Diagnostic>

    public companion object {
        public const val DF_TYPE: String = "snark.pdfExporter"
    }
}
