package net.allenpixel.obfuscator.core.config;

import net.allenpixel.obfuscator.UserPreferences;
import net.allenpixel.obfuscator.core.util.SystemEnvironmentConstants;
import net.allenpixel.obfuscator.core.util.LiraUtils;

public abstract class HiddenOptionFlags extends SystemEnvironmentConstants {
    public static final String PATH_SEPARATOR = System.getProperty("path.separator", ";");
    public static final UserPreferences USER_PREFERENCES = new UserPreferences(SystemEnvironmentConstants.USER_DIR);
    public static final int PROCESSOR_COUNT = Runtime.getRuntime().availableProcessors();
    public static final String CANARY_PROPERTY_01 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_01"
    );
    public static final boolean CANARY_PROPERTY_02 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_02", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_03 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_03", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_04 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_04"
    );
    public static final boolean CANARY_PROPERTY_05 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_05", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_06 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_06", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_07 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_07"
    );
    public static final boolean CANARY_PROPERTY_08 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_08", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_09 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_09", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_10 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_10"
    );
    public static final boolean CANARY_PROPERTY_11 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_11", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_12 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_12", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_13 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_13"
    );
    public static final boolean CANARY_PROPERTY_14 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_14", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_15 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_15", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_16 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_16"
    );
    public static final boolean CANARY_PROPERTY_17 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_17", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_18 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_18", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_19 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_19"
    );
    public static final boolean CANARY_PROPERTY_20 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_20", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_21 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_21", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_22 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_22"
    );
    public static final boolean CANARY_PROPERTY_23 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_23", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_24 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_24", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_25 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_25"
    );
    public static final boolean CANARY_PROPERTY_26 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_26", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_27 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_27", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_28 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_28"
    );
    public static final boolean CANARY_PROPERTY_29 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_29", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_30 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_30", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_31 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_31"
    );
    public static final boolean CANARY_PROPERTY_32 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_32", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_33 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_33", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_34 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_34"
    );
    public static final boolean CANARY_PROPERTY_35 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_35", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_36 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_36", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_37 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_37"
    );
    public static final boolean CANARY_PROPERTY_38 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_38", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_39 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_39", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_40 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_40"
    );
    public static final boolean CANARY_PROPERTY_41 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_41", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_42 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_42", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_43 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_43"
    );
    public static final boolean CANARY_PROPERTY_44 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_44", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_45 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_45", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_46 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_46"
    );
    public static final boolean CANARY_PROPERTY_47 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_47", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_48 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_48", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_49 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_49"
    );
    public static final boolean CANARY_PROPERTY_50 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_50", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_51 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_51", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_52 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_52"
    );
    public static final boolean CANARY_PROPERTY_53 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_53", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_54 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_54", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_55 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_55"
    );
    public static final boolean CANARY_PROPERTY_56 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_56", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_57 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_57", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_58 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_58"
    );
    public static final boolean CANARY_PROPERTY_59 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_59", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_60 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_60", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_61 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_61"
    );
    public static final boolean CANARY_PROPERTY_62 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_62", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_63 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_63", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_64 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_64"
    );
    public static final boolean CANARY_PROPERTY_65 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_65", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_66 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_66", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_67 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_67"
    );
    public static final boolean CANARY_PROPERTY_68 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_68", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_69 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_69", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_70 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_70"
    );
    public static final boolean CANARY_PROPERTY_71 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_71", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_72 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_72", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_73 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_73"
    );
    public static final boolean CANARY_PROPERTY_74 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_74", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_75 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_75", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_76 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_76"
    );
    public static final boolean CANARY_PROPERTY_77 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_77", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_78 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_78", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_79 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_79"
    );
    public static final boolean CANARY_PROPERTY_80 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_80", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_81 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_81", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_82 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_82"
    );
    public static final boolean CANARY_PROPERTY_83 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_83", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_84 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_84", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_85 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_85"
    );
    public static final boolean CANARY_PROPERTY_86 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_86", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_87 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_87", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_88 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_88"
    );
    public static final boolean CANARY_PROPERTY_89 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_89", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_90 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_90", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_91 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_91"
    );
    public static final boolean CANARY_PROPERTY_92 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_92", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_93 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_93", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_94 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_94"
    );
    public static final boolean CANARY_PROPERTY_95 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_95", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_96 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_96", ""
            )
            .equals("false");
    public static final String CANARY_PROPERTY_97 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_97"
    );
    public static final boolean CANARY_PROPERTY_98 = LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_98", "false"
            )
            .equals("true");
    public static final boolean CANARY_PROPERTY_99 = !LiraUtils.getSystemProperty("LIRA_CANARY_PROPERTY_99", ""
            )
            .equals("false");
    public static final String NEW_CHANGE_LOG_ENCODING = LiraUtils.getSystemProperty("LIRA_NEW_CHANGE_LOG_ENCODING"
    );
    public static final String JAD_ENCODING = LiraUtils.getSystemProperty("LIRA_JAD_ENCODING"
    );
    public static final String SCRIPT_ENCODING = LiraUtils.getSystemProperty("LIRA_SCRIPT_ENCODING"
    );
    public static final boolean RANDOMIZE_OBFUSCATION = LiraUtils.getSystemProperty("LIRA_RANDOMIZE_OBFUSCATION", "false"
            )
            .equals("true");
    public static final boolean MARK_RENAMED_LOCALS;
    public static final boolean VERBOSE_STRING_ENCRYPTION;
    public static final boolean MARK_ADDED_MEMBERS_SYNTHETIC;
    public static final boolean RENAME_TEMP_OUTPUT_FILE;
    public static final boolean FIXED_TOTALLY_UNCHANGED;
    public static final boolean REFLECTION_WARNINGS;
    public static final boolean TEST_HIERARCHY;
    public static final boolean ALLOW_RENAME_MAIN;
    public static final boolean FIX_MANIFEST_MAIN_METHODS;
    public static final boolean DELETE_EMPTY_DIRECTORIES;
    public static final boolean APPLY_CHANGE_LOG_EXCLUSIONS;
    public static final String EXCEPTION_OBFUSCATION_USE_EXCEPTION;
    public static final String EXCEPTION_OBFUSCATION_EXTRA_EXCEPTIONS;
    public static final boolean FLOW_EXCLUDES_EXCEPTION_OBFUSCATION;
    public static final String STACK_MAP_ALGORITHM;
    public static final boolean FORCE_FULL_STACK_MAP_FRAMES;
    public static final boolean REBUILD_ALL_STACK_MAPS;
    public static final boolean IGNORE_MISSING_MEMBERS;
    public static final String AUTO_REFLECTION_MIN_HASH_LENGTH;
    public static final String AUTO_REFLECTION_MAX_CANDIDATES;
    public static final boolean AUTO_REFLECTION_METHOD_KEYS;
    public static final String RANDOM_SEED;
    public static final boolean PROGUARD_STYLE;
    public static final String DEFAULT_DIR;
    public static final boolean MARK_GENERATED_CLASS_NAMES;
    public static final boolean SKIP_REFERENCE_INDEXING;
    public static final boolean ALLOW_DUPLICATE_MANIFEST_ENTRIES;
    public static final boolean RESOLVE_REFLECTION_UNKNOWN_ARGS;
    public static final boolean PARSE_ONLY;
    public static final boolean FOLLOW_MANIFEST_CLASS_PATH;
    public static final boolean DONT_ADD_WATERMARK;
    public static final boolean USE_ACCESSED_CLASS_FOR_REFERENCES;
    public static final boolean ALT_REFERENCE_LABEL_PLACEMENT;
    public static final boolean OBFUSCATE_ALL_MEMBER_REFERENCES;
    public static final boolean REFERENCE_OBFUSCATION_METHOD_KEYS;
    public static final boolean STACK_MAP_USE_ALL_LOCALS;
    public static final boolean KEEP_UNCHANGED_MANIFEST_ENTRIES;
    public static final boolean TEST_JVM_VERSION;
    public static final boolean DEBUG_REDIRECT_OUT;
    public static final String AUTO_REFLECTION_OVERRIDE_INDEX;
    public static final String AUTO_REFLECTION_OVERRIDE_LENGTH;
    public static final boolean ADJUST_LOCALS;
    public static final boolean ALWAYS_CHECK_RESERVED_CLASS_NAMES;
    public static final boolean USE_BOOLEAN_IS_GETTER_TYPE;
    public static final boolean STRING_ENCRYPT_INTERN;
    public static final boolean OBFUSCATE_REFERENCES_INDY;
    public static final boolean OBFUSCATE_JDK_MEMBER_REFERENCES;
    public static final boolean FORCE_FULL_SIZE_FEATURES;
    public static final boolean DISABLE_FULL_SIZE_FEATURES;
    public static final boolean NO_STRING_OPAQUE_PREDICATES;
    public static final boolean TRIM_XML_TEXT;
    public static final boolean COPY_ARCHIVE_DIRECTORIES;
    public static final boolean TRANSLATE_PROGUARD_UNEXCLUDES;
    public static final boolean SEVEN_BIT_STRING_KEYS;
    public static final boolean FIXED_PARAMETER_KEY;
    public static final boolean CHANGE_LOG_PARAMETER_DETAILS;
    public static final boolean DEBUG_PARAMETER_CHANGE_LOG;
    public static final String CLASS_INIT_SPEC_FILE;
    public static final String RELATIONSHIP_FILE;
    public static final String FALSE_CLASS_INIT_SPEC_FILE;
    public static final boolean STRING_ENCRYPT_DES;
    public static final boolean STRING_ENCRYPT_INDY;
    public static final boolean INTEGER_ENCRYPT_DES;
    public static final boolean LONG_ENCRYPT_DES;
    public static final boolean INTEGER_ENCRYPT_INDY;
    public static final boolean LONG_ENCRYPT_INDY;
    public static final boolean ALLOW_TEMP_FILES_IN_CLASSPATH;
    public static final boolean ASSERT_SPRING_BEAN_CLASS;
    public static final String LAF_NAME;
    public static final boolean REBUILD_PARAMETER_MAPS;
    public static final boolean MATCH_ORIGINAL_NAMES;
    public static final String METHOD_PARAMETER_MAP_CLASS;
    public static final boolean USE_PARALLEL;
    public static final boolean SYNCHRONIZE_PARAMETER_LOOKUP;
    public static final String EXTRA_XML_FILE_TYPES;
    public static final boolean TRANSLATE_KOTLIN;
    public static final boolean MARK_OBFUSCATED_PARAMS_VARARGS;
    public static final boolean REMOVE_CORRUPT_CLASS;
    public static final boolean PROCESS_YAML;
    public static final boolean PROCESS_PROPERTIES;
    public static final String PROPERTIES_ENCODING;
    public static final boolean DETERMINISTIC_OUTPUT;
    public static final boolean ENCRYPT_TRIVIAL_INTEGERS;
    public static final boolean ENCRYPT_TRIVIAL_LONGS;
    public static final String FRAME_CHECK_MODE;
    public static final boolean FOLLOW_LAMBDA_METHOD_HANDLES;
    public static final boolean PRESERVE_ZIP_ENTRY_TIMES;
    public static final boolean NO_RANDOM_INSERTION_POINTS;
    public static final boolean INSERT_AT_METHOD_START;
    public static final boolean SKIP_EXCEPTION_HANDLER_OBFUSCATION;
    public static final boolean SKIP_STRING_CONCAT_ANALYSIS;
    public static final boolean SKIP_STRING_BUILDER_ANALYSIS;
    public static final boolean MATCH_UNRESOLVED_SUPERTYPES;
    public static final boolean SKIP_SUPERTYPE_MATCHING;
    public static final boolean CHECK_REPEATED_PARAMETER_CHANGES;
    public static final boolean ALWAYS_REGENERATE_PARAM_LAYOUT;
    public static final boolean PREPEND_PROGUARD_CLASSPATH;
    public static final boolean STRICT_TRY_CATCH_ANALYSIS;
    public static final boolean FORCE_BASIC_SIZE_FEATURES;
    public static final boolean DISABLE_BASIC_SIZE_FEATURES;
    public static final boolean NO_REFERENCE_PARAMETER_KEYS;
    public static final boolean KEEP_UNUSED_PARAMETER_SLOTS;
    public static final boolean ALWAYS_TRUE_OPAQUE_PREDICATES;
    public static final boolean OBJECT_OPAQUE_PREDICATE_TYPES;
    public static final boolean ABORT_ON_PARAMETER_CONFLICT;
    public static final boolean SHUFFLE_MEMBERS;
    public static final boolean CHECK_SMALL_CHANGE_SETS;
    public static final boolean NO_AUTO_REFLECTION_METHOD_KEYS;
    public static final boolean SIMPLE_PARAMETER_KEYS;
    public static final boolean SKIP_PARAMETER_MAP_REBUILD;
    public static final boolean SKIP_HIERARCHY_INIT_ORDER;
    public static final boolean SKIP_SPECIFIED_INIT_ORDER;
    public static final boolean UNLINKED_PARAMETER_CHANGE_NODES;
    public static final boolean NO_REFERENCE_METHOD_KEYS;
    public static final boolean NO_METHOD_KEY_FLOW_OBFUSCATION;
    public static final boolean XOR_INDY_OPCODE_KEY;
    public static final String PARAMETER_KEY_SIZE_OVERRIDE;
    public static final boolean CHANGE_OVERRIDDEN_METHOD_PARAMETERS;
    public static final boolean NO_METHOD_HANDLES_LOOKUP;
    public static final boolean SKIP_UNRELATED_PARAMETER_CHANGES;
    public static final boolean NO_JAVA7_INDY;
    public static final boolean ALLOW_HASH_NAMES_IN_NAME_FILE;
    public static final boolean DONT_SHUFFLE_REFERENCE_OPCODES;
    public static final boolean SKIP_PARAMETER_LIST_REUSE;
    public static final boolean STRICT_CLASS_INIT_ORDER;
    public static final boolean RANDOM_CLASS_INIT_LINKS;
    public static final boolean NO_CLASS_INIT_LINKS;
    public static final String EXTRA_PARAMETER_ODDS;
    public static final String EXTRA_PARAMETER_COUNT;
    public static final boolean SKIP_BOOTSTRAP_METHOD_PROCESSING;
    public static final boolean LARGE_PARAMETER_KEYS;
    public static final boolean NO_PARAMETER_KEY_SIZE_LIMIT;
    public static final boolean RENAME_PARTIAL_DOTTED_STRINGS;
    public static final boolean DONT_RENAME_SLASHED_STRINGS;
    public static final boolean DONT_RENAME_DOTTED_STRINGS;
    public static final boolean TRANSLATE_KOTLIN_METADATA;
    public static final boolean LOG_REFERENCE_INCLUSION_MATCHES;
    public static final boolean DONT_SHUFFLE_CONSTANT_POOL;
    public static final boolean DONT_SHUFFLE_PARAMETERS;
    public static final boolean DONT_SHUFFLE_LOCAL_SLOTS;
    public static final boolean LENIENT_TRY_CATCH_ANALYSIS;
    public static final boolean OBFUSCATE_INTERFACE_PARAMETERS;
    public static final boolean ALWAYS_ADD_EXTRA_PARAMETERS;
    public static final boolean DOT_MESSAGE_SUFFIX;
    public static final boolean DONT_SHUFFLE_NAME_CHARS;
    public static final boolean KEEP_FIELD_ACCESSOR_TYPES;
    public static final boolean ALT_METHOD_NAME_CHARS;
    public static final boolean ALT_FIELD_NAME_CHARS;
    public static final boolean SINGLE_REFERENCE_PASS;
    public static final boolean ALWAYS_INLINE_INT_CONSTANTS;
    public static final boolean IGNORE_METHOD_SIZE_LIMIT;
    public static final boolean USE_PLAIN_RANDOM;
    public static final boolean NO_COLON_SPLIT_XML_NAMES;
    public static final boolean KEEP_SOURCE_FILE_NAMES;
    public static final boolean FORCE_SKIP_FRAME_CHECK;
    public static final boolean ENFORCE_FRAME_CHECK;
    public static final boolean LENIENT_INTERFACE_SUPERTYPE;
    public static final boolean NO_VERSION_STAMP;
    public static final boolean NO_TRANSITIVE_INIT_ORDER;
    public static final boolean RENAME_FILTER_ERRORS_NOT_FATAL;
    public static final boolean SKIP_INHERITED_FIELD_NAMES;
    public static final boolean SKIP_INTERFACE_FIELD_NAMES;
    public static final boolean STOP_AT_FIRST_SPLIT_CANDIDATE;
    public static final boolean STOP_AT_FIRST_BLOCK_SPLIT;
    public static final boolean NO_OPAQUE_INSERTION_SPLIT;
    public static final boolean NO_KEY_INSERTION_SPLIT;
    public static final boolean DONT_UNESCAPE_NAME_FILE;
    public static final boolean VALIDATE_NAME_FILE_IDENTIFIERS;
    public static final boolean TRACK_ALL_PARAMETER_USAGE;


    static {
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_7_EDB1_C4_F", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_D38_CAB9_F", "false"
        );
        MARK_RENAMED_LOCALS = LiraUtils.getSystemProperty("LIRA_MARK_RENAMED_LOCALS", "false"
                )
                .equals("true");
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_0_A6330_B9", "false"
        );
        VERBOSE_STRING_ENCRYPTION = LiraUtils.getSystemProperty("LIRA_VERBOSE_STRING_ENCRYPTION", "false"
                )
                .equals("true");
        MARK_ADDED_MEMBERS_SYNTHETIC = LiraUtils.getSystemProperty("LIRA_MARK_ADDED_MEMBERS_SYNTHETIC", "false"
                )
                .equals("true");
        RENAME_TEMP_OUTPUT_FILE = !LiraUtils.getSystemProperty("LIRA_RENAME_TEMP_OUTPUT_FILE", ""
                )
                .equals("false");
        FIXED_TOTALLY_UNCHANGED = LiraUtils.getSystemProperty("LIRA_FIXED_TOTALLY_UNCHANGED", "false"
                )
                .equals("true");
        REFLECTION_WARNINGS = !LiraUtils.getSystemProperty("LIRA_REFLECTION_WARNINGS", ""
                )
                .equals("false");
        TEST_HIERARCHY = !LiraUtils.getSystemProperty("LIRA_TEST_HIERARCHY", ""
                )
                .equals("false");
        ALLOW_RENAME_MAIN = LiraUtils.getSystemProperty("LIRA_ALLOW_RENAME_MAIN", ""
                )
                .equals("true");
        FIX_MANIFEST_MAIN_METHODS = !LiraUtils.getSystemProperty("LIRA_FIX_MANIFEST_MAIN_METHODS", "true"
                )
                .equals("false");
        DELETE_EMPTY_DIRECTORIES = LiraUtils.getSystemProperty("LIRA_DELETE_EMPTY_DIRECTORIES", "false"
                )
                .equals("true");
        APPLY_CHANGE_LOG_EXCLUSIONS = !LiraUtils.getSystemProperty("LIRA_APPLY_CHANGE_LOG_EXCLUSIONS", ""
                )
                .equals("false");
        EXCEPTION_OBFUSCATION_USE_EXCEPTION = LiraUtils.getSystemProperty("LIRA_EXCEPTION_OBFUSCATION_USE_EXCEPTION"
        );
        EXCEPTION_OBFUSCATION_EXTRA_EXCEPTIONS = LiraUtils.getSystemProperty("LIRA_EXCEPTION_OBFUSCATION_EXTRA_EXCEPTIONS"
        );
        FLOW_EXCLUDES_EXCEPTION_OBFUSCATION = LiraUtils.getSystemProperty("LIRA_FLOW_EXCLUDES_EXCEPTION_OBFUSCATION", "false"
                )
                .equals("true");
        STACK_MAP_ALGORITHM = LiraUtils.getSystemProperty("LIRA_STACK_MAP_ALGORITHM", "0"
        );
        FORCE_FULL_STACK_MAP_FRAMES = LiraUtils.getSystemProperty("LIRA_FORCE_FULL_STACK_MAP_FRAMES", "false"
                )
                .equals("true");
        REBUILD_ALL_STACK_MAPS = LiraUtils.getSystemProperty("LIRA_REBUILD_ALL_STACK_MAPS", "false"
                )
                .equals("true");
        IGNORE_MISSING_MEMBERS = LiraUtils.getSystemProperty("LIRA_IGNORE_MISSING_MEMBERS", "false"
                )
                .equals("true");
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_62708020", "false"
        );
        AUTO_REFLECTION_MIN_HASH_LENGTH = LiraUtils.getSystemProperty("LIRA_AUTO_REFLECTION_MIN_HASH_LENGTH"
        );
        AUTO_REFLECTION_MAX_CANDIDATES = LiraUtils.getSystemProperty("LIRA_AUTO_REFLECTION_MAX_CANDIDATES"
        );
        AUTO_REFLECTION_METHOD_KEYS = !LiraUtils.getSystemProperty("LIRA_AUTO_REFLECTION_METHOD_KEYS", "true"
                )
                .equals("false");
        RANDOM_SEED = LiraUtils.getSystemProperty("LIRA_RANDOM_SEED"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_C13_CCC94"
        );
        PROGUARD_STYLE = LiraUtils.getSystemProperty("LIRA_PROGUARD_STYLE", "false"
                )
                .equals("true");
        DEFAULT_DIR = LiraUtils.getSystemProperty("LIRA_DEFAULT_DIR"
        );
        MARK_GENERATED_CLASS_NAMES = LiraUtils.getSystemProperty("LIRA_MARK_GENERATED_CLASS_NAMES", "false"
                )
                .equals("true");
        SKIP_REFERENCE_INDEXING = LiraUtils.getSystemProperty("LIRA_SKIP_REFERENCE_INDEXING", "false"
                )
                .equals("true");
        ALLOW_DUPLICATE_MANIFEST_ENTRIES = LiraUtils.getSystemProperty("LIRA_ALLOW_DUPLICATE_MANIFEST_ENTRIES", "false"
                )
                .equals("true");
        RESOLVE_REFLECTION_UNKNOWN_ARGS = LiraUtils.getSystemProperty("LIRA_RESOLVE_REFLECTION_UNKNOWN_ARGS", "false"
                )
                .equals("true");
        PARSE_ONLY = LiraUtils.getSystemProperty("LIRA_PARSE_ONLY", "false"
                )
                .equals("true");
        FOLLOW_MANIFEST_CLASS_PATH = LiraUtils.getSystemProperty("LIRA_FOLLOW_MANIFEST_CLASS_PATH", "false"
                )
                .equals("true");
        DONT_ADD_WATERMARK = LiraUtils.getSystemProperty("LIRA_DONT_ADD_WATERMARK", "false"
                )
                .equals("true");
        USE_ACCESSED_CLASS_FOR_REFERENCES = LiraUtils.getSystemProperty("LIRA_USE_ACCESSED_CLASS_FOR_REFERENCES", "false"
                )
                .equals("true");
        ALT_REFERENCE_LABEL_PLACEMENT = !LiraUtils.getSystemProperty("LIRA_ALT_REFERENCE_LABEL_PLACEMENT", ""
                )
                .equals("false");
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_0_E9_A1_A6_F", "false"
        );
        OBFUSCATE_ALL_MEMBER_REFERENCES = LiraUtils.getSystemProperty("LIRA_OBFUSCATE_ALL_MEMBER_REFERENCES", "false"
                )
                .equals("true");
        REFERENCE_OBFUSCATION_METHOD_KEYS = !LiraUtils.getSystemProperty("LIRA_REFERENCE_OBFUSCATION_METHOD_KEYS", "true"
                )
                .equals("false");
        STACK_MAP_USE_ALL_LOCALS = LiraUtils.getSystemProperty("LIRA_STACK_MAP_USE_ALL_LOCALS", "false"
                )
                .equals("true");
        KEEP_UNCHANGED_MANIFEST_ENTRIES = LiraUtils.getSystemProperty("LIRA_KEEP_UNCHANGED_MANIFEST_ENTRIES", "false"
                )
                .equals("true");
        TEST_JVM_VERSION = !LiraUtils.getSystemProperty("LIRA_TEST_JVM_VERSION", "true"
                )
                .equals("false");
        DEBUG_REDIRECT_OUT = LiraUtils.getSystemProperty("LIRA_DEBUG_REDIRECT_OUT", "false"
                )
                .equals("true");
        AUTO_REFLECTION_OVERRIDE_INDEX = LiraUtils.getSystemProperty("LIRA_AUTO_REFLECTION_OVERRIDE_INDEX"
        );
        AUTO_REFLECTION_OVERRIDE_LENGTH = LiraUtils.getSystemProperty("LIRA_AUTO_REFLECTION_OVERRIDE_LENGTH"
        );
        ADJUST_LOCALS = !LiraUtils.getSystemProperty("LIRA_ADJUST_LOCALS", "true"
                )
                .equals("false");
        ALWAYS_CHECK_RESERVED_CLASS_NAMES = LiraUtils.getSystemProperty("LIRA_ALWAYS_CHECK_RESERVED_CLASS_NAMES", "false"
                )
                .equals("true");
        USE_BOOLEAN_IS_GETTER_TYPE = LiraUtils.getSystemProperty("LIRA_USE_BOOLEAN_IS_GETTER_TYPE", "false"
                )
                .equals("true");
        STRING_ENCRYPT_INTERN = !LiraUtils.getSystemProperty("LIRA_STRING_ENCRYPT_INTERN", "true"
                )
                .equals("false");
        OBFUSCATE_REFERENCES_INDY = !LiraUtils.getSystemProperty("LIRA_OBFUSCATE_REFERENCES_INDY", "true"
                )
                .equals("false");
        OBFUSCATE_JDK_MEMBER_REFERENCES = !LiraUtils.getSystemProperty("LIRA_OBFUSCATE_JDK_MEMBER_REFERENCES", "true"
                )
                .equals("false");
        FORCE_FULL_SIZE_FEATURES = LiraUtils.getSystemProperty("LIRA_FORCE_FULL_SIZE_FEATURES", "false"
                )
                .equals("true");
        DISABLE_FULL_SIZE_FEATURES = LiraUtils.getSystemProperty("LIRA_DISABLE_FULL_SIZE_FEATURES", "false"
                )
                .equals("true");
        NO_STRING_OPAQUE_PREDICATES = LiraUtils.getSystemProperty("LIRA_NO_STRING_OPAQUE_PREDICATES", "false"
                )
                .equals("true");
        TRIM_XML_TEXT = !LiraUtils.getSystemProperty("LIRA_TRIM_XML_TEXT", "true"
                )
                .equals("false");
        COPY_ARCHIVE_DIRECTORIES = !LiraUtils.getSystemProperty("LIRA_COPY_ARCHIVE_DIRECTORIES", "true"
                )
                .equals("false");
        TRANSLATE_PROGUARD_UNEXCLUDES = LiraUtils.getSystemProperty("LIRA_TRANSLATE_PROGUARD_UNEXCLUDES", "false"
                )
                .equals("true");
        SEVEN_BIT_STRING_KEYS = !LiraUtils.getSystemProperty("LIRA_SEVEN_BIT_STRING_KEYS", "true"
                )
                .equals("false");
        FIXED_PARAMETER_KEY = LiraUtils.getSystemProperty("LIRA_FIXED_PARAMETER_KEY", "false"
                )
                .equals("true");
        CHANGE_LOG_PARAMETER_DETAILS = LiraUtils.getSystemProperty("LIRA_CHANGE_LOG_PARAMETER_DETAILS", "false"
                )
                .equals("true");
        DEBUG_PARAMETER_CHANGE_LOG = LiraUtils.getSystemProperty("LIRA_DEBUG_PARAMETER_CHANGE_LOG", "false"
                )
                .equals("true");
        CLASS_INIT_SPEC_FILE = LiraUtils.getSystemProperty("LIRA_CLASS_INIT_SPEC_FILE"
        );
        RELATIONSHIP_FILE = LiraUtils.getSystemProperty("LIRA_RELATIONSHIP_FILE"
        );
        FALSE_CLASS_INIT_SPEC_FILE = LiraUtils.getSystemProperty("LIRA_FALSE_CLASS_INIT_SPEC_FILE"
        );
        STRING_ENCRYPT_DES = !LiraUtils.getSystemProperty("LIRA_STRING_ENCRYPT_DES", "true"
                )
                .equals("false");
        STRING_ENCRYPT_INDY = !LiraUtils.getSystemProperty("LIRA_STRING_ENCRYPT_INDY", "true"
                )
                .equals("false");
        INTEGER_ENCRYPT_DES = !LiraUtils.getSystemProperty("LIRA_INTEGER_ENCRYPT_DES", "true"
                )
                .equals("false");
        LONG_ENCRYPT_DES = !LiraUtils.getSystemProperty("LIRA_LONG_ENCRYPT_DES", "true"
                )
                .equals("false");
        INTEGER_ENCRYPT_INDY = !LiraUtils.getSystemProperty("LIRA_INTEGER_ENCRYPT_INDY", "true"
                )
                .equals("false");
        LONG_ENCRYPT_INDY = !LiraUtils.getSystemProperty("LIRA_LONG_ENCRYPT_INDY", "true"
                )
                .equals("false");
        ALLOW_TEMP_FILES_IN_CLASSPATH = !LiraUtils.getSystemProperty("LIRA_ALLOW_TEMP_FILES_IN_CLASSPATH", "true"
                )
                .equals("false");
        ASSERT_SPRING_BEAN_CLASS = !LiraUtils.getSystemProperty("LIRA_ASSERT_SPRING_BEAN_CLASS", "true"
                )
                .equals("false");
        LAF_NAME = LiraUtils.getSystemProperty("LIRA_LAF_NAME"
        );
        REBUILD_PARAMETER_MAPS = !LiraUtils.getSystemProperty("LIRA_REBUILD_PARAMETER_MAPS", "true"
                )
                .equals("false");
        MATCH_ORIGINAL_NAMES = LiraUtils.getSystemProperty("LIRA_MATCH_ORIGINAL_NAMES", "false"
                )
                .equals("true");
        METHOD_PARAMETER_MAP_CLASS = LiraUtils.getSystemProperty("LIRA_METHOD_PARAMETER_MAP_CLASS"
        );
        USE_PARALLEL = !LiraUtils.getSystemProperty("LIRA_USE_PARALLEL", "true"
                )
                .equals("false");
        SYNCHRONIZE_PARAMETER_LOOKUP = LiraUtils.getSystemProperty("LIRA_SYNCHRONIZE_PARAMETER_LOOKUP", "false"
                )
                .equals("true");
        EXTRA_XML_FILE_TYPES = LiraUtils.getSystemProperty("LIRA_EXTRA_XML_FILE_TYPES"
        );
        TRANSLATE_KOTLIN = !LiraUtils.getSystemProperty("LIRA_TRANSLATE_KOTLIN", "true"
                )
                .equals("false");
        MARK_OBFUSCATED_PARAMS_VARARGS = LiraUtils.getSystemProperty("LIRA_MARK_OBFUSCATED_PARAMS_VARARGS", "false"
                )
                .equals("true");
        REMOVE_CORRUPT_CLASS = LiraUtils.getSystemProperty("LIRA_REMOVE_CORRUPT_CLASS", "false"
                )
                .equals("true");
        PROCESS_YAML = !LiraUtils.getSystemProperty("LIRA_PROCESS_YAML", "true"
                )
                .equals("false");
        PROCESS_PROPERTIES = !LiraUtils.getSystemProperty("LIRA_PROCESS_PROPERTIES", "true"
                )
                .equals("false");
        PROPERTIES_ENCODING = LiraUtils.getSystemProperty("LIRA_PROPERTIES_ENCODING"
        );
        DETERMINISTIC_OUTPUT = LiraUtils.getSystemProperty("LIRA_DETERMINISTIC_OUTPUT", "false"
                )
                .equals("true");
        ENCRYPT_TRIVIAL_INTEGERS = LiraUtils.getSystemProperty("LIRA_ENCRYPT_TRIVIAL_INTEGERS", "false"
                )
                .equals("true");
        ENCRYPT_TRIVIAL_LONGS = LiraUtils.getSystemProperty("LIRA_ENCRYPT_TRIVIAL_LONGS", "false"
                )
                .equals("true");
        FRAME_CHECK_MODE = LiraUtils.getSystemProperty("LIRA_FRAME_CHECK_MODE"
        );
        FOLLOW_LAMBDA_METHOD_HANDLES = !LiraUtils.getSystemProperty("LIRA_FOLLOW_LAMBDA_METHOD_HANDLES", "true"
                )
                .equals("false");
        PRESERVE_ZIP_ENTRY_TIMES = LiraUtils.getSystemProperty("LIRA_PRESERVE_ZIP_ENTRY_TIMES", "false"
                )
                .equals("true");
        NO_RANDOM_INSERTION_POINTS = LiraUtils.getSystemProperty("LIRA_NO_RANDOM_INSERTION_POINTS", "false"
                )
                .equals("true");
        INSERT_AT_METHOD_START = LiraUtils.getSystemProperty("LIRA_INSERT_AT_METHOD_START", "false"
                )
                .equals("true");
        SKIP_EXCEPTION_HANDLER_OBFUSCATION = LiraUtils.getSystemProperty("LIRA_SKIP_EXCEPTION_HANDLER_OBFUSCATION", "false"
                )
                .equals("true");
        SKIP_STRING_CONCAT_ANALYSIS = LiraUtils.getSystemProperty("LIRA_SKIP_STRING_CONCAT_ANALYSIS", "false"
                )
                .equals("true");
        SKIP_STRING_BUILDER_ANALYSIS = LiraUtils.getSystemProperty("LIRA_SKIP_STRING_BUILDER_ANALYSIS", "false"
                )
                .equals("true");
        MATCH_UNRESOLVED_SUPERTYPES = LiraUtils.getSystemProperty("LIRA_MATCH_UNRESOLVED_SUPERTYPES", "false"
                )
                .equals("true");
        SKIP_SUPERTYPE_MATCHING = LiraUtils.getSystemProperty("LIRA_SKIP_SUPERTYPE_MATCHING", "false"
                )
                .equals("true");
        CHECK_REPEATED_PARAMETER_CHANGES = LiraUtils.getSystemProperty("LIRA_CHECK_REPEATED_PARAMETER_CHANGES", "false"
                )
                .equals("true");
        ALWAYS_REGENERATE_PARAM_LAYOUT = LiraUtils.getSystemProperty("LIRA_ALWAYS_REGENERATE_PARAM_LAYOUT", "false"
                )
                .equals("true");
        PREPEND_PROGUARD_CLASSPATH = LiraUtils.getSystemProperty("LIRA_PREPEND_PROGUARD_CLASSPATH", "false"
                )
                .equals("true");
        STRICT_TRY_CATCH_ANALYSIS = LiraUtils.getSystemProperty("LIRA_STRICT_TRY_CATCH_ANALYSIS", "false"
                )
                .equals("true");
        FORCE_BASIC_SIZE_FEATURES = LiraUtils.getSystemProperty("LIRA_FORCE_BASIC_SIZE_FEATURES", "false"
                )
                .equals("true");
        DISABLE_BASIC_SIZE_FEATURES = LiraUtils.getSystemProperty("LIRA_DISABLE_BASIC_SIZE_FEATURES", "false"
                )
                .equals("true");
        NO_REFERENCE_PARAMETER_KEYS = LiraUtils.getSystemProperty("LIRA_NO_REFERENCE_PARAMETER_KEYS", "false"
                )
                .equals("true");
        KEEP_UNUSED_PARAMETER_SLOTS = LiraUtils.getSystemProperty("LIRA_KEEP_UNUSED_PARAMETER_SLOTS", "false"
                )
                .equals("true");
        ALWAYS_TRUE_OPAQUE_PREDICATES = LiraUtils.getSystemProperty("LIRA_ALWAYS_TRUE_OPAQUE_PREDICATES", "false"
                )
                .equals("true");
        OBJECT_OPAQUE_PREDICATE_TYPES = LiraUtils.getSystemProperty("LIRA_OBJECT_OPAQUE_PREDICATE_TYPES", "false"
                )
                .equals("true");
        ABORT_ON_PARAMETER_CONFLICT = LiraUtils.getSystemProperty("LIRA_ABORT_ON_PARAMETER_CONFLICT", "false"
                )
                .equals("true");
        SHUFFLE_MEMBERS = LiraUtils.getSystemProperty("LIRA_SHUFFLE_MEMBERS", "false"
                )
                .equals("true");
        CHECK_SMALL_CHANGE_SETS = LiraUtils.getSystemProperty("LIRA_CHECK_SMALL_CHANGE_SETS", "false"
                )
                .equals("true");
        NO_AUTO_REFLECTION_METHOD_KEYS = LiraUtils.getSystemProperty("LIRA_NO_AUTO_REFLECTION_METHOD_KEYS", "false"
                )
                .equals("true");
        SIMPLE_PARAMETER_KEYS = LiraUtils.getSystemProperty("LIRA_SIMPLE_PARAMETER_KEYS", "false"
                )
                .equals("true");
        SKIP_PARAMETER_MAP_REBUILD = LiraUtils.getSystemProperty("LIRA_SKIP_PARAMETER_MAP_REBUILD", "false"
                )
                .equals("true");
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_5_A7_D3_E9_F", "false"
        );
        SKIP_HIERARCHY_INIT_ORDER = LiraUtils.getSystemProperty("LIRA_SKIP_HIERARCHY_INIT_ORDER", "false"
                )
                .equals("true");
        SKIP_SPECIFIED_INIT_ORDER = LiraUtils.getSystemProperty("LIRA_SKIP_SPECIFIED_INIT_ORDER", "false"
                )
                .equals("true");
        UNLINKED_PARAMETER_CHANGE_NODES = LiraUtils.getSystemProperty("LIRA_UNLINKED_PARAMETER_CHANGE_NODES", "false"
                )
                .equals("true");
        NO_REFERENCE_METHOD_KEYS = LiraUtils.getSystemProperty("LIRA_NO_REFERENCE_METHOD_KEYS", "false"
                )
                .equals("true");
        NO_METHOD_KEY_FLOW_OBFUSCATION = LiraUtils.getSystemProperty("LIRA_NO_METHOD_KEY_FLOW_OBFUSCATION", "false"
                )
                .equals("true");
        XOR_INDY_OPCODE_KEY = LiraUtils.getSystemProperty("LIRA_XOR_INDY_OPCODE_KEY", "false"
                )
                .equals("true");
        PARAMETER_KEY_SIZE_OVERRIDE = LiraUtils.getSystemProperty("LIRA_PARAMETER_KEY_SIZE_OVERRIDE"
        );
        CHANGE_OVERRIDDEN_METHOD_PARAMETERS = LiraUtils.getSystemProperty("LIRA_CHANGE_OVERRIDDEN_METHOD_PARAMETERS", "false"
                )
                .equals("true");
        NO_METHOD_HANDLES_LOOKUP = LiraUtils.getSystemProperty("LIRA_NO_METHOD_HANDLES_LOOKUP", "false"
                )
                .equals("true");
        SKIP_UNRELATED_PARAMETER_CHANGES = LiraUtils.getSystemProperty("LIRA_SKIP_UNRELATED_PARAMETER_CHANGES", "false"
                )
                .equals("true");
        NO_JAVA7_INDY = LiraUtils.getSystemProperty("LIRA_NO_JAVA7_INDY", "false"
                )
                .equals("true");
        ALLOW_HASH_NAMES_IN_NAME_FILE = LiraUtils.getSystemProperty("LIRA_ALLOW_HASH_NAMES_IN_NAME_FILE", "false"
                )
                .equals("true");
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_9_D152017", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_6_BE473_C0", "false"
        );
        DONT_SHUFFLE_REFERENCE_OPCODES = LiraUtils.getSystemProperty("LIRA_DONT_SHUFFLE_REFERENCE_OPCODES", "false"
                )
                .equals("true");
        SKIP_PARAMETER_LIST_REUSE = LiraUtils.getSystemProperty("LIRA_SKIP_PARAMETER_LIST_REUSE", "false"
                )
                .equals("true");
        STRICT_CLASS_INIT_ORDER = LiraUtils.getSystemProperty("LIRA_STRICT_CLASS_INIT_ORDER", "false"
                )
                .equals("true");
        RANDOM_CLASS_INIT_LINKS = LiraUtils.getSystemProperty("LIRA_RANDOM_CLASS_INIT_LINKS", "false"
                )
                .equals("true");
        NO_CLASS_INIT_LINKS = LiraUtils.getSystemProperty("LIRA_NO_CLASS_INIT_LINKS", "false"
                )
                .equals("true");
        EXTRA_PARAMETER_ODDS = LiraUtils.getSystemProperty("LIRA_EXTRA_PARAMETER_ODDS"
        );
        EXTRA_PARAMETER_COUNT = LiraUtils.getSystemProperty("LIRA_EXTRA_PARAMETER_COUNT"
        );
        SKIP_BOOTSTRAP_METHOD_PROCESSING = LiraUtils.getSystemProperty("LIRA_SKIP_BOOTSTRAP_METHOD_PROCESSING", "false"
                )
                .equals("true");
        LARGE_PARAMETER_KEYS = LiraUtils.getSystemProperty("LIRA_LARGE_PARAMETER_KEYS", "false"
                )
                .equals("true");
        NO_PARAMETER_KEY_SIZE_LIMIT = LiraUtils.getSystemProperty("LIRA_NO_PARAMETER_KEY_SIZE_LIMIT", "false"
                )
                .equals("true");
        RENAME_PARTIAL_DOTTED_STRINGS = LiraUtils.getSystemProperty("LIRA_RENAME_PARTIAL_DOTTED_STRINGS", "false"
                )
                .equals("true");
        DONT_RENAME_SLASHED_STRINGS = LiraUtils.getSystemProperty("LIRA_DONT_RENAME_SLASHED_STRINGS", "false"
                )
                .equals("true");
        DONT_RENAME_DOTTED_STRINGS = LiraUtils.getSystemProperty("LIRA_DONT_RENAME_DOTTED_STRINGS", "false"
                )
                .equals("true");
        TRANSLATE_KOTLIN_METADATA = LiraUtils.getSystemProperty("LIRA_TRANSLATE_KOTLIN_METADATA", "false"
                )
                .equals("true");
        LOG_REFERENCE_INCLUSION_MATCHES = LiraUtils.getSystemProperty("LIRA_LOG_REFERENCE_INCLUSION_MATCHES", "false"
                )
                .equals("true");
        DONT_SHUFFLE_CONSTANT_POOL = LiraUtils.getSystemProperty("LIRA_DONT_SHUFFLE_CONSTANT_POOL", "false"
                )
                .equals("true");
        DONT_SHUFFLE_PARAMETERS = LiraUtils.getSystemProperty("LIRA_DONT_SHUFFLE_PARAMETERS", "false"
                )
                .equals("true");
        DONT_SHUFFLE_LOCAL_SLOTS = LiraUtils.getSystemProperty("LIRA_DONT_SHUFFLE_LOCAL_SLOTS", "false"
                )
                .equals("true");
        LENIENT_TRY_CATCH_ANALYSIS = LiraUtils.getSystemProperty("LIRA_LENIENT_TRY_CATCH_ANALYSIS", "false"
                )
                .equals("true");
        OBFUSCATE_INTERFACE_PARAMETERS = LiraUtils.getSystemProperty("LIRA_OBFUSCATE_INTERFACE_PARAMETERS", "false"
                )
                .equals("true");
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_D8_EA3447", "false"
        );
        ALWAYS_ADD_EXTRA_PARAMETERS = LiraUtils.getSystemProperty("LIRA_ALWAYS_ADD_EXTRA_PARAMETERS", "false"
                )
                .equals("true");
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_A0_DB2_B89", "false"
        );
        DOT_MESSAGE_SUFFIX = LiraUtils.getSystemProperty("LIRA_DOT_MESSAGE_SUFFIX", "false"
                )
                .equals("true");
        DONT_SHUFFLE_NAME_CHARS = LiraUtils.getSystemProperty("LIRA_DONT_SHUFFLE_NAME_CHARS", "false"
                )
                .equals("true");
        KEEP_FIELD_ACCESSOR_TYPES = LiraUtils.getSystemProperty("LIRA_KEEP_FIELD_ACCESSOR_TYPES", "false"
                )
                .equals("true");
        ALT_METHOD_NAME_CHARS = LiraUtils.getSystemProperty("LIRA_ALT_METHOD_NAME_CHARS", "false"
                )
                .equals("true");
        ALT_FIELD_NAME_CHARS = LiraUtils.getSystemProperty("LIRA_ALT_FIELD_NAME_CHARS", "false"
                )
                .equals("true");
        SINGLE_REFERENCE_PASS = LiraUtils.getSystemProperty("LIRA_SINGLE_REFERENCE_PASS", "false"
                )
                .equals("true");
        ALWAYS_INLINE_INT_CONSTANTS = LiraUtils.getSystemProperty("LIRA_ALWAYS_INLINE_INT_CONSTANTS", "false"
                )
                .equals("true");
        IGNORE_METHOD_SIZE_LIMIT = LiraUtils.getSystemProperty("LIRA_IGNORE_METHOD_SIZE_LIMIT", "false"
                )
                .equals("true");
        USE_PLAIN_RANDOM = LiraUtils.getSystemProperty("LIRA_USE_PLAIN_RANDOM", "false"
                )
                .equals("true");
        NO_COLON_SPLIT_XML_NAMES = LiraUtils.getSystemProperty("LIRA_NO_COLON_SPLIT_XML_NAMES", "false"
                )
                .equals("true");
        KEEP_SOURCE_FILE_NAMES = LiraUtils.getSystemProperty("LIRA_KEEP_SOURCE_FILE_NAMES", "false"
                )
                .equals("true");
        FORCE_SKIP_FRAME_CHECK = LiraUtils.getSystemProperty("LIRA_FORCE_SKIP_FRAME_CHECK", "false"
                )
                .equals("true");
        ENFORCE_FRAME_CHECK = LiraUtils.getSystemProperty("LIRA_ENFORCE_FRAME_CHECK", "false"
                )
                .equals("true");
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_B06_C2243", "false"
        );
        LENIENT_INTERFACE_SUPERTYPE = LiraUtils.getSystemProperty("LIRA_LENIENT_INTERFACE_SUPERTYPE", "false"
                )
                .equals("true");
        NO_VERSION_STAMP = LiraUtils.getSystemProperty("LIRA_NO_VERSION_STAMP", "false"
                )
                .equals("true");
        NO_TRANSITIVE_INIT_ORDER = LiraUtils.getSystemProperty("LIRA_NO_TRANSITIVE_INIT_ORDER", "false"
                )
                .equals("true");
        RENAME_FILTER_ERRORS_NOT_FATAL = LiraUtils.getSystemProperty("LIRA_RENAME_FILTER_ERRORS_NOT_FATAL", "false"
                )
                .equals("true");
        SKIP_INHERITED_FIELD_NAMES = LiraUtils.getSystemProperty("LIRA_SKIP_INHERITED_FIELD_NAMES", "false"
                )
                .equals("true");
        SKIP_INTERFACE_FIELD_NAMES = LiraUtils.getSystemProperty("LIRA_SKIP_INTERFACE_FIELD_NAMES", "false"
                )
                .equals("true");
        STOP_AT_FIRST_SPLIT_CANDIDATE = LiraUtils.getSystemProperty("LIRA_STOP_AT_FIRST_SPLIT_CANDIDATE", "false"
                )
                .equals("true");
        STOP_AT_FIRST_BLOCK_SPLIT = LiraUtils.getSystemProperty("LIRA_STOP_AT_FIRST_BLOCK_SPLIT", "false"
                )
                .equals("true");
        NO_OPAQUE_INSERTION_SPLIT = LiraUtils.getSystemProperty("LIRA_NO_OPAQUE_INSERTION_SPLIT", "false"
                )
                .equals("true");
        NO_KEY_INSERTION_SPLIT = LiraUtils.getSystemProperty("LIRA_NO_KEY_INSERTION_SPLIT", "false"
                )
                .equals("true");
        DONT_UNESCAPE_NAME_FILE = LiraUtils.getSystemProperty("LIRA_DONT_UNESCAPE_NAME_FILE", "false"
                )
                .equals("true");
        VALIDATE_NAME_FILE_IDENTIFIERS = LiraUtils.getSystemProperty("LIRA_VALIDATE_NAME_FILE_IDENTIFIERS", "false"
                )
                .equals("true");
        TRACK_ALL_PARAMETER_USAGE = LiraUtils.getSystemProperty("LIRA_TRACK_ALL_PARAMETER_USAGE", "false"
                )
                .equals("true");
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_B4852_A35", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_EF848_AEA", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_48384_F36", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_A1_BDDAAB", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_80_BFCBA7", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_87835_F98", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_780_AEF19", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_E32_E9_FF3", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_824261_E1", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_0_CB07_F93", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_C1073413", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_A72_B0_CA7", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_05_E8618_B", "false"
        );
        LiraUtils.getSystemProperty("LIRA_INTERNAL_UNUSED_368_A6786", "false"
        );
    }


    private HiddenOptionFlags() {
    }
}
