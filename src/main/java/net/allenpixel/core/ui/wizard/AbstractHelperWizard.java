package net.allenpixel.core.ui.wizard;

import net.allenpixel.UserPreferences;
import net.allenpixel.core.archive.InputFileLocation;
import net.allenpixel.core.classfile.hierarchy.FacetClasspath;
import net.allenpixel.core.config.ExclusionWizardSettings;
import net.allenpixel.core.config.HiddenOptionFlags;
import net.allenpixel.core.config.ObfuscateOptions;
import net.allenpixel.core.config.ReferenceObfIncludeStore;
import net.allenpixel.core.config.TrimExcludeSettings;
import net.allenpixel.core.config.TrimOptions;
import net.allenpixel.core.exceptions.FacetException;
import net.allenpixel.core.log.AbstractMessageLog;
import net.allenpixel.core.script.ScriptEnvironment;
import net.allenpixel.core.script.parser.ast.ASTExcludeStatement;
import net.allenpixel.core.script.parser.ast.ASTObfuscateReferencesIncludeStatement;
import net.allenpixel.core.script.parser.ast.ASTTrimExcludeStatement;
import net.allenpixel.core.ui.FacetMainWindow;
import net.allenpixel.core.ui.dialog.HelperDialogMarker;
import net.allenpixel.core.util.SystemEnvironmentConstants;
import net.allenpixel.core.util.FacetStringUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.StringTokenizer;

public abstract class AbstractHelperWizard implements HelperDialogMarker {
    private static String lastHelperScript;
    public static final String continuationIndent;
    public boolean classesChanged;
    public ExclusionWizardSettings exclusionSettings;
    public String saveDirectory;
    public ObfuscateOptions obfuscateOptions;
    public boolean trimExclusionsSkipped;
    public InputFileLocation[] openedLocations;
    public ReferenceObfIncludeStore referenceIncludeStore;
    public boolean trimSkipped;
    public TrimExcludeSettings trimExcludeSettings;
    public FacetClasspath classpath;
    public TrimOptions trimOptions = new TrimOptions(SystemEnvironmentConstants.USER_DIR);
    public FacetMainWindow mainWindow;
    public ScriptEnvironment scriptEnvironment;
    public UserPreferences userPreferences;

    public void onReferenceInclusionsResult(int ba) throws FacetException, IOException {
        this.referenceIncludeStore.saveToFile(SystemEnvironmentConstants.USER_DIR, "Facet_OB_REF.ser");
        if (ba == 1) {
            if (this.saveDirectory == null) {
                this.showDefaultSaveDialog();
            } else {
                this.showSaveDialog(this.saveDirectory);
            }
        } else if (ba == 2 || ba == 5) {
            this.showDefaultObfuscateOptions();
        }
    }

    public AbstractHelperWizard(FacetMainWindow facetMainWindow, ScriptEnvironment scriptEnvironment1, UserPreferences userPreferences1) {
        this.mainWindow = facetMainWindow;
        this.scriptEnvironment = scriptEnvironment1;
        this.userPreferences = userPreferences1;
        facetMainWindow.setEnabled(false);
        facetMainWindow.setBusy(true);
        this.showIntroduction();
    }

    public abstract void showSaveDialog(String string);

    public abstract void finishWizard();


    static {
        setLastHelperScript();
        continuationIndent = FacetStringUtils.pad("", 76, 12, 32);
    }


    public abstract void showDefaultObfuscateOptions();

    public static void setLastHelperScript() {
        lastHelperScript = null;
    }

    public static String getLastHelperScript() {
        return lastHelperScript;
    }

    public final String buildEquivalentScript(String string, InputFileLocation[] inputFileLocations) {
        StringBuilder stringBuilder = new StringBuilder(1000);
        stringBuilder.append(AbstractMessageLog.buildGeneratedByHeader(string));
        String string1 = this.classpath.getClasspath();
        if (string1 != null && string1.length() > 0) {
            StringTokenizer stringTokenizer = new StringTokenizer(string1, SystemEnvironmentConstants.PATH_SEPARATOR_String);
            int ba = stringTokenizer.countTokens();

            for (int i = 0; i < ba; i++) {
                String string2 = stringTokenizer.nextToken();
                if (i == 0) {
                    stringBuilder.append(HiddenOptionFlags.LINE_SEPARATOR + FacetStringUtils.pad("classpath", 76, 12, 32) + "\"" + string2 + "\"");
                } else {
                    stringBuilder.append(FacetStringUtils.pad("", 76, 12, 32) + "\"" + string2 + "\"");
                }

                if (i < ba - 1) {
                    stringBuilder.append(HiddenOptionFlags.LINE_SEPARATOR);
                } else {
                    stringBuilder.append(";" + HiddenOptionFlags.LINE_SEPARATOR);
                }
            }
        }

        if (inputFileLocations != null && inputFileLocations.length > 0) {
            stringBuilder.append(HiddenOptionFlags.LINE_SEPARATOR + FacetStringUtils.pad("open", 76, 12, 32));
            boolean bl = false;
            if (!this.userPreferences.isOpenNestedArchives()) {
                stringBuilder.append("openNestedArchives=false" + HiddenOptionFlags.LINE_SEPARATOR);
                bl = true;
            }

            for (int i = 0; i < inputFileLocations.length; i++) {
                if (bl) {
                    stringBuilder.append(continuationIndent);
                }

                stringBuilder.append("\"" + inputFileLocations[i].getName() + "\"");
                if (i < inputFileLocations.length - 1) {
                    stringBuilder.append(HiddenOptionFlags.LINE_SEPARATOR);
                } else {
                    stringBuilder.append(";" + HiddenOptionFlags.LINE_SEPARATOR);
                }

                bl = true;
            }
        }

        if (!this.trimExclusionsSkipped && this.trimExcludeSettings != null) {
            List list1 = this.trimExcludeSettings.getEntryList();
            if (list1.size() > 0) {
                stringBuilder.append(ASTTrimExcludeStatement.formatTrimExcludeStatement(list1, 12));
            }
        }

        if (!this.trimSkipped && this.trimOptions != null) {
            ArrayList arrayList = new ArrayList();
            arrayList.add("deleteSourceFileAttributes=" + this.trimOptions.a);
            arrayList.add("deleteDeprecatedAttributes=" + this.trimOptions.b);
            arrayList.add("deleteAnnotationAttributes=" + this.trimOptions.d);
            arrayList.add("deleteExceptionAttributes=" + this.trimOptions.e);
            arrayList.add("deleteUnknownAttributes=" + this.trimOptions.c);
            stringBuilder.append(HiddenOptionFlags.LINE_SEPARATOR + FacetStringUtils.pad("trim", 76, 12, 32));

            for (int i = 0; i < arrayList.size(); i++) {
                if (i > 0) {
                    stringBuilder.append(continuationIndent);
                }

                stringBuilder.append((String) arrayList.get(i));
                if (i < arrayList.size() - 1) {
                    stringBuilder.append(HiddenOptionFlags.LINE_SEPARATOR);
                }
            }

            stringBuilder.append(";" + HiddenOptionFlags.LINE_SEPARATOR);
        }

        List list2 = this.exclusionSettings.getEntryList();
        if (list2.size() > 0) {
            stringBuilder.append(ASTExcludeStatement.formatExcludeStatement(list2, 12));
        }

        if (this.referenceIncludeStore != null) {
            List list3 = this.referenceIncludeStore.getEntryList();
            if (list3.size() > 0) {
                stringBuilder.append(
                        ASTObfuscateReferencesIncludeStatement.formatIncludeStatement(list3, ASTObfuscateReferencesIncludeStatement.getKeywordLength() + 1)
                );
            }
        }

        if (this.obfuscateOptions != null) {
            ArrayList arrayList1 = new ArrayList();
            if (this.obfuscateOptions.c) {
                String string5;
                if (this.obfuscateOptions.e) {
                    string5 = "looseChangeLogFileIn";
                } else {
                    string5 = "changeLogFileIn";
                }

                arrayList1.add(string5 + "=\"" + this.obfuscateOptions.g[0].getFileName() + "\"");
            } else {
                arrayList1.add("changeLogFileIn=\"\"");
            }

            if (this.obfuscateOptions.d) {
                arrayList1.add("changeLogFileOut=\"" + this.obfuscateOptions.f + "\"");
            } else {
                arrayList1.add("changeLogFileOut=\"\"");
            }

            if (this.obfuscateOptions.b == 0) {
                arrayList1.add("keepInnerClassInfo=true");
            } else if (this.obfuscateOptions.b == 2) {
                arrayList1.add("keepInnerClassInfo=ifNameNotObfuscated");
            }

            if (this.obfuscateOptions.u == 1) {
                arrayList1.add("keepGenericsInfo=false");
            }

            switch (this.obfuscateOptions.o) {
                case 0:
                    arrayList1.add("obfuscateFlow=none");
                    break;
                case 1:
                    arrayList1.add("obfuscateFlow=light");
                    break;
                case 2:
                    arrayList1.add("obfuscateFlow=normal");
                    break;
                case 3:
                    arrayList1.add("obfuscateFlow=aggressive");
                    break;
                case 4:
                    arrayList1.add("obfuscateFlow=extraAggressive");
            }

            String string6;
            switch (this.obfuscateOptions.C) {
                case 1:
                    string6 = "light";
                    break;
                case 2:
                    string6 = "heavy";
                    break;
                default:
                    string6 = "none";
            }

            arrayList1.add("exceptionObfuscation=" + string6);
            switch (this.obfuscateOptions.as) {
                case 0:
                    arrayList1.add("encryptStringLiterals=none");
                    break;
                case 1:
                    arrayList1.add("encryptStringLiterals=normal");
                    break;
                case 2:
                    arrayList1.add("encryptStringLiterals=aggressive");
                    break;
                case 3:
                    arrayList1.add("encryptStringLiterals=flowObfuscate");
                    break;
                case 4:
                    arrayList1.add("encryptStringLiterals=enhanced");
            }

            switch (this.obfuscateOptions.dZ) {
                case 0:
                    arrayList1.add("encryptIntegerConstants=none");
                    break;
                case 1:
                    arrayList1.add("encryptIntegerConstants=normal");
                    break;
                case 2:
                    arrayList1.add("encryptIntegerConstants=aggressive");
            }

            switch (this.obfuscateOptions.dC) {
                case 0:
                    arrayList1.add("encryptLongConstants=none");
                    break;
                case 1:
                    arrayList1.add("encryptLongConstants=normal");
            }

            String string7;
            switch (this.obfuscateOptions.F.getValue()) {
                case 0:
                    string7 = "true";
                    break;
                case 1:
                    string7 = "false";
                    break;
                default:
                    string7 = "ifInArchive";
            }

            arrayList1.add("mixedCaseClassNames=" + string7);
            if (this.obfuscateOptions.w) {
                arrayList1.add("aggressiveMethodRenaming=true");
            }

            if (this.obfuscateOptions.z) {
                arrayList1.add("randomize=true");
            }

            ObfuscateOptions obfuscateOptions1;
            if (this.obfuscateOptions.s) {
                arrayList1.add("collapsePackagesWithDefault=\"" + this.obfuscateOptions.t + "\"");
                obfuscateOptions1 = this.obfuscateOptions;
            } else {
                obfuscateOptions1 = this.obfuscateOptions;
            }

            if (!obfuscateOptions1.E) {
                arrayList1.add("legalIdentifiers=false");
                obfuscateOptions1 = this.obfuscateOptions;
            } else {
                obfuscateOptions1 = this.obfuscateOptions;
            }

            String string3;
            switch (obfuscateOptions1.B) {
                case 0:
                    string3 = "delete";
                    break;
                case 1:
                    string3 = "keep";
                    break;
                case 2:
                    string3 = "obfuscate";
                    break;
                case 3:
                    string3 = "keepVisibleMethodParameters";
                    break;
                case 4:
                default:
                    string3 = "keepVisibleMethodParametersIfNotObfuscated";
                    break;
                case 5:
                    string3 = "keepMethodParametersIfNotObfuscated";
            }

            arrayList1.add("localVariables=" + string3);
            switch (this.obfuscateOptions.i) {
                case 0:
                    arrayList1.add("lineNumbers=delete");
                    break;
                case 1:
                    arrayList1.add("lineNumbers=scramble");
                    break;
                case 2:
                    arrayList1.add("lineNumbers=keep");
            }

            if (this.obfuscateOptions.x != null && this.obfuscateOptions.x.length() > 0) {
                arrayList1.add("newNamesPrefix=\"" + this.obfuscateOptions.x + "\"");
            }

            arrayList1.add("autoReflectionHandling=" + (this.obfuscateOptions.r == 1 ? "normal" : "none"));
            arrayList1.add("obfuscateReferences=" + (this.obfuscateOptions.aj == 1 ? "normal" : "none"));
            if (this.obfuscateOptions.aj != 0 && this.obfuscateOptions.m != 1) {
                arrayList1.add("obfuscateReferenceStructures=inReferencingClasses");
            }

            if (this.obfuscateOptions.aC != 0) {
                String string4;
                switch (this.obfuscateOptions.aC) {
                    case 1:
                        string4 = "normal";
                        break;
                    case 2:
                        string4 = "random";
                        break;
                    case 3:
                        string4 = "flowObfuscate";
                        break;
                    default:
                        string4 = null;
                }

                arrayList1.add("methodParameterChanges=" + string4);
            }

            if (this.obfuscateOptions.ar) {
                arrayList1.add("keepBalancedLocks=true");
            }

            if (this.obfuscateOptions.d7 != 0) {
                arrayList1.add("obfuscateParameters=normal");
            }

            if (!this.obfuscateOptions.j) {
                arrayList1.add("preverify=false");
            }

            stringBuilder.append(HiddenOptionFlags.LINE_SEPARATOR + FacetStringUtils.pad("obfuscate", 76, 12, 32));

            for (int i = 0; i < arrayList1.size(); i++) {
                if (i > 0) {
                    stringBuilder.append(continuationIndent);
                }

                stringBuilder.append((String) arrayList1.get(i));
                if (i < arrayList1.size() - 1) {
                    stringBuilder.append(HiddenOptionFlags.LINE_SEPARATOR);
                }
            }

            stringBuilder.append(";" + HiddenOptionFlags.LINE_SEPARATOR);
        }

        if (this.saveDirectory != null && this.saveDirectory.length() > 0) {
            stringBuilder.append(
                    HiddenOptionFlags.LINE_SEPARATOR
                            + FacetStringUtils.pad("saveAll", 76, 12, 32)
                            + "archiveCompression"
                            + "="
                            + "all"
                            + " \""
                            + this.saveDirectory
                            + "\";"
                            + HiddenOptionFlags.LINE_SEPARATOR
            );
        }

        return stringBuilder.toString();
    }

    public abstract void showDefaultSaveDialog();

    public abstract void showIntroduction();
}
