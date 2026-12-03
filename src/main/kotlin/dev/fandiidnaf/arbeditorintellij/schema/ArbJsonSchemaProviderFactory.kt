package dev.fandiidnaf.arbeditorintellij.schema

import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.jetbrains.jsonSchema.extension.JsonSchemaFileProvider
import com.jetbrains.jsonSchema.extension.JsonSchemaProviderFactory
import com.jetbrains.jsonSchema.extension.SchemaType
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType

class ArbJsonSchemaProviderFactory : JsonSchemaProviderFactory {

    override fun getProviders(project: Project): List<JsonSchemaFileProvider> {
        return listOf(ArbJsonSchemaFileProvider())
    }

    private class ArbJsonSchemaFileProvider : JsonSchemaFileProvider {
        override fun isAvailable(file: VirtualFile): Boolean = ArbFileType.isArbFile(file)

        override fun getName(): String = "ARB Schema"

        override fun getSchemaFile(): VirtualFile? {
            return JsonSchemaProviderFactory.getResourceFile(
                ArbJsonSchemaProviderFactory::class.java,
                "/schemas/arb.schema.json"
            )
        }

        override fun getSchemaType(): SchemaType = SchemaType.embeddedSchema
    }
}
