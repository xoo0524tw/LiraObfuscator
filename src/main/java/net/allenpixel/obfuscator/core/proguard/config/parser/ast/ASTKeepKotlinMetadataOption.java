package net.allenpixel.obfuscator.core.proguard.config.parser.ast;

public class ASTKeepKotlinMetadataOption extends UnsupportedProGuardOption {
    private static final String OPTION_NAME = "-keepkotlinmetadata";

    @Override
    public String getOptionName() {
        return OPTION_NAME;
    }

    public ASTKeepKotlinMetadataOption() {
        super(67);
    }
}
