package org.pentaho.di.trans.steps.cobolinput;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses the initial fixed-record COBOL copybook subset used by the COBOL input step. */
public final class CobolCopybookParser {
  private static final Pattern ENTRY = Pattern.compile( "^(\\d{1,2})\\s+([A-Z0-9-]+)(.*)$", Pattern.CASE_INSENSITIVE );
  private static final Pattern PICTURE = Pattern.compile( "\\bPIC(?:TURE)?\\s+([A-Z0-9()]+)", Pattern.CASE_INSENSITIVE );
  private static final Pattern USAGE = Pattern.compile(
    "\\b(COMP-3|COMP-4|COMP-5|PACKED-DECIMAL|DISPLAY|COMP|BINARY)\\b", Pattern.CASE_INSENSITIVE );
  private static final Pattern REPEAT = Pattern.compile( "([X9A])(?:\\((\\d+)\\))?", Pattern.CASE_INSENSITIVE );

  public Layout parse( String copybook ) {
    if ( copybook == null || copybook.trim().isEmpty() ) {
      throw new IllegalArgumentException( "COPYBOOK is empty" );
    }

    List<Declaration> declarations = parseDeclarations( copybook );
    List<Node> roots = buildTree( declarations );
    if ( roots.size() != 1 ) {
      throw new IllegalArgumentException( "Exactly one level-01 record is required; found " + roots.size() );
    }

    Node root = roots.get( 0 );
    List<Field> fields = new ArrayList<>();
    int recordLength = assignOffsets( root, 0, root.name, fields );
    if ( recordLength == 0 ) {
      throw new IllegalArgumentException( "Level-01 record has no storage fields: " + root.name );
    }
    return new Layout( root.name, recordLength, fields );
  }

  private List<Declaration> parseDeclarations( String copybook ) {
    List<Declaration> result = new ArrayList<>();
    StringBuilder statement = new StringBuilder();
    int statementLine = 1;
    String[] lines = copybook.split( "\\R", -1 );

    for ( int lineIndex = 0; lineIndex < lines.length; lineIndex++ ) {
      String code = sourceText( lines[lineIndex] );
      if ( code.trim().isEmpty() ) {
        continue;
      }
      if ( statement.length() == 0 ) {
        statementLine = lineIndex + 1;
      }
      statement.append( ' ' ).append( code.trim() );

      int terminator;
      while ( ( terminator = statement.indexOf( "." ) ) >= 0 ) {
        String complete = statement.substring( 0, terminator ).trim();
        if ( !complete.isEmpty() ) {
          result.add( parseDeclaration( complete, statementLine ) );
        }
        statement.delete( 0, terminator + 1 );
        statementLine = lineIndex + 1;
      }
    }

    if ( !statement.toString().trim().isEmpty() ) {
      result.add( parseDeclaration( statement.toString().trim(), statementLine ) );
    }
    return result;
  }

  private String sourceText( String line ) {
    if ( line.length() >= 7 && isSequenceArea( line.substring( 0, 6 ) )
      && isIndicator( line.charAt( 6 ) ) ) {
      char indicator = line.charAt( 6 );
      if ( indicator == '*' || indicator == '/' ) {
        return "";
      }
      if ( indicator == '-' ) {
        throw new IllegalArgumentException( "Continuation lines are not supported yet" );
      }
      return line.substring( 7, Math.min( line.length(), 72 ) );
    }
    int inlineComment = line.indexOf( "*>" );
    return inlineComment >= 0 ? line.substring( 0, inlineComment ) : line;
  }

  private boolean isIndicator( char value ) {
    return value == ' ' || value == '*' || value == '/' || value == '-';
  }

  private boolean isSequenceArea( String value ) {
    for ( int i = 0; i < value.length(); i++ ) {
      if ( !Character.isWhitespace( value.charAt( i ) ) && !Character.isDigit( value.charAt( i ) ) ) {
        return false;
      }
    }
    return true;
  }

  private Declaration parseDeclaration( String statement, int line ) {
    Matcher entry = ENTRY.matcher( statement );
    if ( !entry.matches() ) {
      throw error( line, "Unsupported COPYBOOK statement: " + statement );
    }

    int level = Integer.parseInt( entry.group( 1 ) );
    String name = entry.group( 2 ).toUpperCase( Locale.ROOT );
    String clauses = entry.group( 3 ).trim();
    if ( level == 88 ) {
      return Declaration.condition( level, name );
    }
    if ( level == 66 || level == 77 ) {
      throw error( line, "Level " + level + " entries are not supported yet" );
    }
    if ( clauses.toUpperCase( Locale.ROOT ).contains( "REDEFINES" ) ) {
      throw error( line, "REDEFINES is not supported yet: " + name );
    }
    if ( clauses.toUpperCase( Locale.ROOT ).contains( "OCCURS" ) ) {
      throw error( line, "OCCURS is not supported yet: " + name );
    }
    if ( clauses.matches( "(?is).*\\bCOMP-[12]\\b.*" ) ) {
      throw error( line, "COMP-1 and COMP-2 floating-point fields are not supported yet: " + name );
    }
    if ( clauses.matches( "(?is).*\\b(SEPARATE|SYNCHRONIZED|SYNC)\\b.*" ) ) {
      throw error( line, "Separate sign and synchronized storage clauses are not supported yet: " + name );
    }

    Matcher pictureMatcher = PICTURE.matcher( clauses );
    String picture = pictureMatcher.find() ? pictureMatcher.group( 1 ).toUpperCase( Locale.ROOT ) : null;
    Matcher usageMatcher = USAGE.matcher( clauses );
    String usage = usageMatcher.find() ? usageMatcher.group( 1 ).toUpperCase( Locale.ROOT ) : "DISPLAY";

    if ( picture == null && name.equals( "FILLER" ) ) {
      return Declaration.group( level, name, line, true );
    }
    if ( picture == null && clauses.toUpperCase( Locale.ROOT ).contains( "PIC" ) ) {
      throw error( line, "Invalid PICTURE clause for " + name );
    }
    if ( clauses.toUpperCase( Locale.ROOT ).contains( "USAGE" ) && usage.equals( "DISPLAY" )
      && !clauses.toUpperCase( Locale.ROOT ).matches( ".*\\bDISPLAY\\b.*" ) ) {
      throw error( line, "Unsupported USAGE clause for " + name );
    }
    if ( picture != null && !isSupportedUsage( usage ) ) {
      throw error( line, "Unsupported USAGE " + usage + " for " + name );
    }
    if ( picture != null && !picture.matches( "[S0-9VXA()]+" ) ) {
      throw error( line, "Unsupported PICTURE " + picture + " for " + name );
    }
    return new Declaration( level, name, line, picture, usage, name.equals( "FILLER" ) );
  }

  private boolean isSupportedUsage( String usage ) {
    return "DISPLAY".equals( usage ) || "COMP-3".equals( usage ) || "PACKED-DECIMAL".equals( usage )
      || "COMP".equals( usage ) || "COMP-4".equals( usage ) || "COMP-5".equals( usage ) || "BINARY".equals( usage );
  }

  private List<Node> buildTree( List<Declaration> declarations ) {
    List<Node> roots = new ArrayList<>();
    Deque<Node> parents = new ArrayDeque<>();
    for ( Declaration declaration : declarations ) {
      if ( declaration.condition ) {
        continue;
      }
      Node node = new Node( declaration );
      while ( !parents.isEmpty() && parents.peek().level >= node.level ) {
        parents.pop();
      }
      if ( node.level == 1 ) {
        roots.add( node );
      } else if ( parents.isEmpty() ) {
        throw error( declaration.line, "Field " + node.name + " has no containing group" );
      } else {
        parents.peek().children.add( node );
      }
      if ( node.picture == null ) {
        parents.push( node );
      }
    }
    return roots;
  }

  private int assignOffsets( Node node, int offset, String parentPath, List<Field> fields ) {
    node.offset = offset;
    if ( node.picture != null ) {
      PictureInfo picture = pictureInfo( node.picture, node.usage, node.line );
      node.length = picture.byteLength;
      if ( !node.filler ) {
        fields.add( new Field( parentPath, node.name, node.picture, node.usage, offset, node.length,
          picture.digits, picture.scale ) );
      }
      return node.length;
    }

    int groupLength = 0;
    String groupPath = node.level == 1 ? node.name : parentPath + "_" + node.name;
    for ( Node child : node.children ) {
      groupLength += assignOffsets( child, offset + groupLength, groupPath, fields );
    }
    node.length = groupLength;
    return groupLength;
  }

  private PictureInfo pictureInfo( String picture, String usage, int line ) {
    int digits = 0;
    int characters = 0;
    int scale = 0;
    boolean afterDecimal = false;
    Matcher matcher = REPEAT.matcher( picture );
    int position = 0;
    while ( matcher.find() ) {
      for ( int i = position; i < matcher.start(); i++ ) {
        char symbol = picture.charAt( i );
        if ( symbol == 'V' ) {
          afterDecimal = true;
        } else if ( symbol != 'S' && symbol != '(' && symbol != ')' && !Character.isDigit( symbol ) ) {
          throw error( line, "Unsupported PICTURE symbol " + symbol + " in " + picture );
        }
      }
      char symbol = Character.toUpperCase( matcher.group( 1 ).charAt( 0 ) );
      int repeat = matcher.group( 2 ) == null ? 1 : Integer.parseInt( matcher.group( 2 ) );
      if ( symbol == '9' ) {
        digits += repeat;
        if ( afterDecimal ) {
          scale += repeat;
        }
      } else if ( symbol == 'X' || symbol == 'A' ) {
        characters += repeat;
      }
      position = matcher.end();
    }
    for ( int i = position; i < picture.length(); i++ ) {
      char symbol = picture.charAt( i );
      if ( symbol == 'V' ) {
        afterDecimal = true;
      } else if ( symbol != 'S' && symbol != '(' && symbol != ')' && !Character.isDigit( symbol ) ) {
        throw error( line, "Unsupported PICTURE symbol " + symbol + " in " + picture );
      }
    }

    if ( characters > 0 && digits > 0 ) {
      throw error( line, "Mixed alphanumeric and numeric PICTURE is not supported: " + picture );
    }
    if ( digits == 0 && characters == 0 ) {
      throw error( line, "PICTURE contains no data positions: " + picture );
    }
    if ( "COMP-3".equals( usage ) || "PACKED-DECIMAL".equals( usage ) ) {
      if ( digits == 0 ) {
        throw error( line, "Packed decimal requires a numeric PICTURE: " + picture );
      }
      return new PictureInfo( ( digits + 2 ) / 2, digits, scale );
    }
    if ( "COMP".equals( usage ) || "COMP-4".equals( usage ) || "COMP-5".equals( usage )
      || "BINARY".equals( usage ) ) {
      if ( digits == 0 ) {
        throw error( line, "Binary usage requires a numeric PICTURE: " + picture );
      }
      int bytes = digits <= 4 ? 2 : digits <= 9 ? 4 : digits <= 18 ? 8 : -1;
      if ( bytes < 0 ) {
        throw error( line, "Binary PICTURE exceeds 18 digits: " + picture );
      }
      return new PictureInfo( bytes, digits, scale );
    }
    return new PictureInfo( digits + characters, digits, scale );
  }

  private IllegalArgumentException error( int line, String message ) {
    return new IllegalArgumentException( "COPYBOOK line " + line + ": " + message );
  }

  private static final class Declaration {
    private final int level;
    private final String name;
    private final int line;
    private final String picture;
    private final String usage;
    private final boolean filler;
    private final boolean condition;

    private Declaration( int level, String name, int line, String picture, String usage, boolean filler ) {
      this.level = level;
      this.name = name;
      this.line = line;
      this.picture = picture;
      this.usage = usage;
      this.filler = filler;
      this.condition = false;
    }

    private Declaration( int level, String name ) {
      this.level = level;
      this.name = name;
      this.line = 0;
      this.picture = null;
      this.usage = "DISPLAY";
      this.filler = false;
      this.condition = true;
    }

    private static Declaration group( int level, String name, int line, boolean filler ) {
      return new Declaration( level, name, line, null, "DISPLAY", filler );
    }

    private static Declaration condition( int level, String name ) {
      return new Declaration( level, name );
    }
  }

  private static final class Node {
    private final int level;
    private final String name;
    private final int line;
    private final String picture;
    private final String usage;
    private final boolean filler;
    private final List<Node> children = new ArrayList<>();
    private int offset;
    private int length;

    private Node( Declaration declaration ) {
      level = declaration.level;
      name = declaration.name;
      line = declaration.line;
      picture = declaration.picture;
      usage = declaration.usage;
      filler = declaration.filler;
    }
  }

  private static final class PictureInfo {
    private final int byteLength;
    private final int digits;
    private final int scale;

    private PictureInfo( int byteLength, int digits, int scale ) {
      this.byteLength = byteLength;
      this.digits = digits;
      this.scale = scale;
    }
  }

  public static final class Layout {
    private final String rootName;
    private final int recordLength;
    private final List<Field> fields;

    private Layout( String rootName, int recordLength, List<Field> fields ) {
      this.rootName = rootName;
      this.recordLength = recordLength;
      this.fields = Collections.unmodifiableList( new ArrayList<>( fields ) );
    }

    public String getRootName() {
      return rootName;
    }

    public int getRecordLength() {
      return recordLength;
    }

    public List<Field> getFields() {
      return fields;
    }
  }

  public static final class Field {
    private final String groupPath;
    private final String name;
    private final String picture;
    private final String usage;
    private final int offset;
    private final int byteLength;
    private final int digits;
    private final int scale;

    private Field( String groupPath, String name, String picture, String usage, int offset, int byteLength,
                   int digits, int scale ) {
      this.groupPath = groupPath;
      this.name = name;
      this.picture = picture;
      this.usage = usage;
      this.offset = offset;
      this.byteLength = byteLength;
      this.digits = digits;
      this.scale = scale;
    }

    public String getGroupPath() {
      return groupPath;
    }

    public String getName() {
      return name;
    }

    public String getPicture() {
      return picture;
    }

    public String getUsage() {
      return usage;
    }

    public int getOffset() {
      return offset;
    }

    public int getByteLength() {
      return byteLength;
    }

    public int getDigits() {
      return digits;
    }

    public int getScale() {
      return scale;
    }

    public boolean isSigned() {
      return picture.charAt( 0 ) == 'S';
    }
  }
}