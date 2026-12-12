package org.pentaho.di.trans.steps.cobolinput;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CobolCopybookParserTest {
  @Test
  public void parsesNestedFieldsAndComputesPackedDecimalOffsets() {
    String copybook = "01 CUSTOMER-REC.\n"
      + "   05 CUSTOMER-NAME PIC X(10).\n"
      + "   05 ACCOUNT-GROUP.\n"
      + "      10 ACCOUNT-NUMBER PIC 9(6).\n"
      + "      10 ACCOUNT-BALANCE PIC S9(5)V99 COMP-3.\n";

    CobolCopybookParser.Layout layout = new CobolCopybookParser().parse( copybook );

    assertEquals( "CUSTOMER-REC", layout.getRootName() );
    assertEquals( 20, layout.getRecordLength() );
    assertEquals( 3, layout.getFields().size() );
    assertEquals( 0, layout.getFields().get( 0 ).getOffset() );
    assertEquals( 10, layout.getFields().get( 1 ).getOffset() );
    assertEquals( 16, layout.getFields().get( 2 ).getOffset() );
    assertEquals( 4, layout.getFields().get( 2 ).getByteLength() );
    assertEquals( 2, layout.getFields().get( 2 ).getScale() );
    assertEquals( "CUSTOMER-REC_ACCOUNT-GROUP", layout.getFields().get( 2 ).getGroupPath() );
  }

  @Test
  public void readsFixedFormatSourceAndIgnoresCommentLines() {
    String copybook = "000100 01 RECORD-AREA.\n"
      + "000200* comment\n"
      + "000300  05 VALUE-FIELD PIC 9(4).\n";

    CobolCopybookParser.Layout layout = new CobolCopybookParser().parse( copybook );

    assertEquals( 4, layout.getRecordLength() );
    assertEquals( "VALUE-FIELD", layout.getFields().get( 0 ).getName() );
  }

  @Test
  public void rejectsRedefinesWithCopybookLineNumber() {
    String copybook = "01 RECORD-AREA.\n"
      + "   05 RAW-DATA PIC X(4).\n"
      + "   05 NUMERIC-DATA REDEFINES RAW-DATA PIC 9(4).\n";

    try {
      new CobolCopybookParser().parse( copybook );
    } catch ( IllegalArgumentException e ) {
      assertEquals( true, e.getMessage().contains( "line 3" ) );
      assertEquals( true, e.getMessage().contains( "REDEFINES is not supported" ) );
      return;
    }
    throw new AssertionError( "Expected REDEFINES to be rejected" );
  }

  @Test
  public void rejectsSeparateSignBecauseItChangesStorageLength() {
    String copybook = "01 RECORD-AREA.\n"
      + "   05 AMOUNT PIC S9(4) SIGN IS TRAILING SEPARATE.\n";

    try {
      new CobolCopybookParser().parse( copybook );
    } catch ( IllegalArgumentException e ) {
      assertEquals( true, e.getMessage().contains( "Separate sign" ) );
      return;
    }
    throw new AssertionError( "Expected separate sign to be rejected" );
  }

  @Test
  public void rejectsRecordWithoutStorageFields() {
    try {
      new CobolCopybookParser().parse( "01 EMPTY-RECORD.\n" );
    } catch ( IllegalArgumentException e ) {
      assertEquals( true, e.getMessage().contains( "no storage fields" ) );
      return;
    }
    throw new AssertionError( "Expected empty record to be rejected" );
  }
}