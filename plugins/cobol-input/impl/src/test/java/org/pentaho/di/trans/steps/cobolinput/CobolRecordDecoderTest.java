package org.pentaho.di.trans.steps.cobolinput;

import static org.junit.Assert.assertEquals;

import java.math.BigDecimal;
import java.nio.charset.Charset;

import org.junit.Test;

public class CobolRecordDecoderTest {
  private static final Charset EBCDIC = Charset.forName( "Cp037" );

  @Test
  public void decodesEbcdicDisplayAndPackedDecimal() {
    String copybook = "01 RECORD-AREA.\n"
      + "   05 CUSTOMER-NAME PIC X(4).\n"
      + "   05 DISPLAY-AMOUNT PIC 9(4).\n"
      + "   05 PACKED-AMOUNT PIC S9(5)V99 COMP-3.\n";
    CobolCopybookParser.Layout layout = new CobolCopybookParser().parse( copybook );
    byte[] name = "ACME".getBytes( EBCDIC );
    byte[] display = "0123".getBytes( EBCDIC );
    byte[] packed = new byte[] { 0x12, 0x34, 0x56, 0x7C };
    byte[] record = new byte[name.length + display.length + packed.length];
    System.arraycopy( name, 0, record, 0, name.length );
    System.arraycopy( display, 0, record, name.length, display.length );
    System.arraycopy( packed, 0, record, name.length + display.length, packed.length );

    Object[] values = new CobolRecordDecoder().decode( record, layout, EBCDIC );

    assertEquals( "ACME", values[0] );
    assertEquals( new BigDecimal( "123" ), values[1] );
    assertEquals( new BigDecimal( "12345.67" ), values[2] );
  }

  @Test
  public void decodesNegativePackedDecimal() {
    String copybook = "01 RECORD-AREA.\n   05 AMOUNT PIC S9(3)V9 COMP-3.\n";
    CobolCopybookParser.Layout layout = new CobolCopybookParser().parse( copybook );

    Object[] values = new CobolRecordDecoder().decode( new byte[] { 0x00, 0x12, 0x3D }, layout, EBCDIC );

    assertEquals( new BigDecimal( "-12.3" ), values[0] );
  }

  @Test
  public void decodesUnsignedBinaryWithoutSignExtending() {
    String copybook = "01 RECORD-AREA.\n   05 AMOUNT PIC 9(4) COMP.\n";
    CobolCopybookParser.Layout layout = new CobolCopybookParser().parse( copybook );

    Object[] values = new CobolRecordDecoder().decode( new byte[] { (byte) 0xFF, (byte) 0xFF }, layout, EBCDIC );

    assertEquals( new BigDecimal( "65535" ), values[0] );
  }
}