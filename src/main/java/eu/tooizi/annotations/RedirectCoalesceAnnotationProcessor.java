package eu.tooizi.annotations;

import com.google.auto.service.AutoService;
import com.sun.source.util.Trees;
import com.sun.tools.javac.api.JavacTrees;
import com.sun.tools.javac.code.Flags;
import com.sun.tools.javac.code.TypeTag;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;
import com.sun.tools.javac.tree.JCTree;
import com.sun.tools.javac.tree.JCTree.*;
import com.sun.tools.javac.tree.TreeMaker;
import com.sun.tools.javac.util.Context;
import com.sun.tools.javac.util.List;
import com.sun.tools.javac.util.Name;
import com.sun.tools.javac.util.Names;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.annotation.processing.*;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.*;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.tools.Diagnostic;

@SupportedAnnotationTypes(
    {
        "eu.tooizi.annotations.RedirectGetter",
        "eu.tooizi.annotations.RedirectSetter",
        "eu.tooizi.annotations.RedirectionTarget"
    }
)
@SupportedSourceVersion(SourceVersion.RELEASE_17)
@AutoService(Processor.class)
public class RedirectCoalesceAnnotationProcessor extends AbstractProcessor {
  private JavacTrees trees;
  private TreeMaker treeMaker;
  private Names names;

  @Override
  public synchronized void init(ProcessingEnvironment processingEnv) {
    super.init(processingEnv);
    Trees t = Trees.instance(processingEnv);
    this.trees = (JavacTrees) t;
    Context ctx = ((JavacProcessingEnvironment) processingEnv).getContext();
    this.treeMaker = TreeMaker.instance(ctx);
    this.names = Names.instance(ctx);
  }

  @Override
  public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
    if (roundEnv.processingOver()) return false;

    Map<TypeElement, VariableElement> redirectionTargets = new HashMap<>();
    for (Element e : roundEnv.getElementsAnnotatedWith(RedirectionTarget.class)) {
      if (e.getKind() != ElementKind.FIELD) continue;
      VariableElement field = (VariableElement) e;
      TypeElement owner = (TypeElement) field.getEnclosingElement();
      if (redirectionTargets.containsKey(owner)) {
        error(field, "Only one @RedirectionTarget is allowed per class.");
        continue;
      }
      // Validate type to be the same as owning class
      TypeMirror ownerType = owner.asType();
      if (!processingEnv.getTypeUtils().isSameType(ownerType, field.asType())) {
        error(field, "@RedirectionTarget field must have the same type as its enclosing class.");
        continue;
      }
      redirectionTargets.put(owner, field);
    }

    // Group getters/setters by owner
    Map<TypeElement, java.util.List<VariableElement>> getters = new HashMap<>();
    Map<TypeElement, java.util.List<VariableElement>> setters = new HashMap<>();

    for (Element e : roundEnv.getElementsAnnotatedWith(RedirectGetter.class)) {
      if (e.getKind() != ElementKind.FIELD) continue;
      VariableElement f = (VariableElement) e;
      TypeElement owner = (TypeElement) f.getEnclosingElement();
      if (!redirectionTargets.containsKey(owner)) {
        error(f, "@RedirectGetter used but no @RedirectionTarget field found in the same class.");
        continue;
      }
      getters.computeIfAbsent(owner, k -> new java.util.ArrayList<>()).add(f);
    }

    for (Element e : roundEnv.getElementsAnnotatedWith(RedirectSetter.class)) {
      if (e.getKind() != ElementKind.FIELD) continue;
      VariableElement f = (VariableElement) e;
      TypeElement owner = (TypeElement) f.getEnclosingElement();
      if (!redirectionTargets.containsKey(owner)) {
        error(f, "@RedirectSetter used but no @RedirectionTarget field found in the same class.");
        continue;
      }
      setters.computeIfAbsent(owner, k -> new java.util.ArrayList<>()).add(f);
    }

    for (Map.Entry<TypeElement, VariableElement> entry : redirectionTargets.entrySet()) {
      TypeElement owner = entry.getKey();
      VariableElement targetField = entry.getValue();
      JCClassDecl classDecl = trees.getTree(owner);
      if (classDecl == null) continue;

      java.util.List<VariableElement> getterFields = getters.getOrDefault(owner, java.util.Collections.emptyList());
      java.util.List<VariableElement> setterFields = setters.getOrDefault(owner, java.util.Collections.emptyList());

      // Inject methods for getters
      for (VariableElement f : getterFields) {
        boolean coalesce = getCoalesce(f);
        addGetterIfMissing(classDecl, f, targetField, coalesce);
      }
      // Inject methods for setters
      for (VariableElement f : setterFields) {
        addSetterIfMissing(classDecl, f, targetField);
      }
    }

    return false; // allow other processors
  }

  private boolean getCoalesce(VariableElement field) {
    RedirectGetter ann = field.getAnnotation(RedirectGetter.class);
    return ann != null && ann.coalesce();
  }

  private void addSetterIfMissing(JCClassDecl classDecl, VariableElement field, VariableElement targetField) {
    String methodName = setterName(field);
    if (hasMethod(classDecl, methodName, 1)) return;

    JCVariableDecl targetVar = (JCVariableDecl) trees.getTree(targetField);
    JCVariableDecl fieldVar = (JCVariableDecl) trees.getTree(field);

    Name mName = names.fromString(methodName);

    Name paramName = names.fromString(field.getSimpleName().toString());
    JCVariableDecl param = treeMaker.VarDef(treeMaker.Modifiers(Flags.PARAMETER), paramName, fieldVar.vartype, null);

    // Body: this.<target>. <field> = <param>;
    JCExpressionStatement assign = treeMaker.Exec(
        treeMaker.Assign(
            treeMaker.Select(
                treeMaker.Select(treeMaker.Ident(names._this), targetVar.getName()),
                fieldVar.getName()
            ),
            treeMaker.Ident(paramName)
        )
    );

    JCBlock body = treeMaker.Block(0, List.of(assign));
    JCMethodDecl method = treeMaker.MethodDef(
        treeMaker.Modifiers(Flags.PUBLIC),
        mName,
        treeMaker.TypeIdent(TypeTag.VOID),
        List.nil(),
        List.of(param),
        List.nil(),
        body,
        null
    );

    classDecl.defs = classDecl.defs.append(method);
  }

  private void addGetterIfMissing(JCClassDecl classDecl, VariableElement field, VariableElement targetField, boolean coalesce) {
    boolean isBooleanLike = isBooleanLike(field);
    String methodName = isBooleanLike ? booleanGetterName(field) : getterName(field);
    if (hasMethod(classDecl, methodName, 0)) return;

    JCVariableDecl targetVar = (JCVariableDecl) trees.getTree(targetField);
    JCVariableDecl fieldVar = (JCVariableDecl) trees.getTree(field);

    Name mName = names.fromString(methodName);

    JCExpression returnType = fieldVar.vartype;

    JCExpression innerSelect = treeMaker.Select(
        treeMaker.Select(treeMaker.Ident(names._this), targetVar.getName()),
        fieldVar.getName()
    );

    JCStatement retStatement;

    if (coalesce && !isPrimitive(field)) {
      Name tmp = names.fromString("__st_tmp_" + fieldVar.getName());
      JCVariableDecl tmpVar = treeMaker.VarDef(
          treeMaker.Modifiers(0),
          tmp,
          returnType,
          innerSelect
      );
      JCIf ifNull = treeMaker.If(
          treeMaker.Binary(JCTree.Tag.EQ, treeMaker.Ident(tmp), treeMaker.Literal(TypeTag.BOT, null)),
          treeMaker.Exec(treeMaker.Assign(treeMaker.Ident(tmp), treeMaker.Select(treeMaker.Ident(names._this), fieldVar.getName()))),
          null
      );
      retStatement = treeMaker.Return(treeMaker.Ident(tmp));
      JCBlock body = treeMaker.Block(0, List.of(tmpVar, ifNull, retStatement));

      JCMethodDecl method = treeMaker.MethodDef(
          treeMaker.Modifiers(Flags.PUBLIC),
          mName,
          returnType,
          List.nil(),
          List.nil(),
          List.nil(),
          body,
          null
      );
      classDecl.defs = classDecl.defs.append(method);
      return;
    } else {
      retStatement = treeMaker.Return(innerSelect);
    }

    JCBlock body = treeMaker.Block(0, List.of(retStatement));

    JCMethodDecl method = treeMaker.MethodDef(
        treeMaker.Modifiers(Flags.PUBLIC),
        mName,
        returnType,
        List.nil(),
        List.nil(),
        List.nil(),
        body,
        null
    );

    classDecl.defs = classDecl.defs.append(method);
  }

  private boolean hasMethod(JCClassDecl classDecl, String name, int paramCount) {
    for (JCTree def : classDecl.defs) {
      if (def instanceof JCMethodDecl m) {
        if (Objects.equals(m.getName().toString(), name) && m.params.size() == paramCount) {
          return true;
        }
      }
    }
    return false;
  }

  private String setterName(VariableElement field) {
    String base = capitalize(field.getSimpleName().toString());
    return "set" + base;
  }

  private String getterName(VariableElement field) {
    String base = capitalize(field.getSimpleName().toString());
    return "get" + base;
  }

  private String booleanGetterName(VariableElement field) {
    String base = capitalize(field.getSimpleName().toString());
    return "is" + base;
  }

  private String capitalize(String s) {
    if (s.isEmpty()) return s;
    return Character.toUpperCase(s.charAt(0)) + s.substring(1);
  }

  private boolean isPrimitive(VariableElement field) {
    return field.asType().getKind().isPrimitive();
  }

  private boolean isBooleanLike(VariableElement field) {
    TypeKind k = field.asType().getKind();
    if (k == TypeKind.BOOLEAN) return true;
    return field.asType().toString().equals("java.lang.Boolean");
  }

  private void error(Element e, String msg) {
    processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, msg, e);
  }
}
