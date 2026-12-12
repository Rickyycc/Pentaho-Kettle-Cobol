package org.pentaho.di.trans.steps.cobolinput;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/** Decodes a fixed-length record using a parsed COPYBOOK layout. */
public final class CobolRecordDecoder {
  public Object[] decode( byte[] record, CobolCopybookParser.Layout layout, Charset charset ) {
    if ( record.length != layout.getRecordLength() ) {
      throw new IllegalArgumentException( "Expected " + layout.getRecordLength() + " bytes, got " + record.length );
    }

    List<CobolCopybookParser.Field> fields = layout.getFields();
    Object[] values = new Object[fields.size()];
    for ( int i = 0; i < fields.size(); i++ ) {
      CobolCopybookParser.Field field = fields.get( i );
      byte[] bytes = new byte[field.getByteLength()];
      System.arraycopy( record, field.getOffset(), bytes, 0, bytes.length );
      if ( field.getDigits() == 0 ) {
        values[i] = new String( bytes, charset );
      } else if ( "COMP-3".equals( field.getUsage() ) || "PACKED-DECIMAL".equals( field.getUsage() ) ) {
        values[i] = decodePackedDecimal( bytes, field );
      } else if ( "COMP".equals( field.getUsage() ) || "COMP-4".equals( field.getUsage() )
        || "COMP-5".equals( field.getUsage() ) || "BINARY".equals( field.getUsage() ) ) {
        BigInteger integer = field.isSigned() ? new BigInteger( bytes ) : new BigInteger( 1, bytes );
        values[i] = new BigDecimal( integer, field.getScale() );
      } else {
        values[i] = decodeDisplay( bytes, field, charset );
      }
    }
    return values;
  }

  private BigDecimal decodePackedDecimal( byte[] bytes, CobolCopybookParser.Field field ) {
    List<Integer> nibbles = new ArrayList<>( bytes.length * 2 );
    for ( byte value : bytes ) {
      nibbles.add( ( value >> 4 ) & 0x0F );
      nibbles.add( value & 0x0F );
    }

    int sign = nibbles.remove( nibbles.size() - 1 );
    boolean negative;
    if ( sign == 0x0D || sign == 0x0B ) {
      negative = true;
    } else if ( sign == 0x0C || sign == 0x0F || sign == 0x0A || sign == 0x0E ) {
      negative = false;
    } else {
      throw invalidValue( field, "invalid packed-decimal sign nibble " + sign );
    }

    while ( nibbles.size() > field.getDigits() && nibbles.get( 0 ) == 0 ) {
      nibbles.remove( 0 );
    }
    if ( nibbles.size() != field.getDigits() ) {
      throw invalidValue( field, "packed-decimal digit count does not match PICTURE" );
    }
    StringBuilder digits = new StringBuilder( nibbles.size() );
    for ( Integer nibble : nibbles ) {
      if ( nibble > 9 ) {
        throw invalidValue( field, "invalid packed-decimal digit nibble " + nibble );
      }
      digits.append( nibble );
    }
    BigInteger integer = new BigInteger( digits.toString() );
    if ( negative ) {
      integer = integer.negate();
    }
    return new BigDecimal( integer, field.getScale() );
  }

  private BigDecimal decodeDisplay( byte[] bytes, CobolCopybookParser.Field field, Charset charset ) {
    StringBuilder digits = new StringBuilder( bytes.length );
    boolean negative = false;
    boolean hasDigit = false;
    for ( byte value : bytes ) {
      int unsigned = value & 0xFF;
      int zone = unsigned >> 4;
      int digit = unsigned & 0x0F;
      if ( digit <= 9 && ( zone == 0xF || zone == 0xC || zone == 0xD || zone == 0xA || zone == 0xB
          || zone == 0xE ) ) {
        digits.append( digit );
        hasDigit = true;
        negative |= zone == 0xD || zone == 0xB;
        continue;
      }

      char character = new String( new byte[] { value }, charset ).charAt( 0 );
      if ( character >= '0' && character <= '9' ) {
        digits.append( character );
        hasDigit = true;
      } else if ( character == '-' ) {
        negative = true;
      } else if ( character != '+' && !Character.isWhitespace( character ) ) {
        throw invalidValue( field, "invalid DISPLAY numeric byte " + unsigned );
      }
    }
    if ( !hasDigit ) {
      return null;
    }
    if ( digits.length() != field.getDigits() ) {
      throw invalidValue( field, "DISPLAY digit count does not match PICTURE" );
    }
    BigInteger integer = new BigInteger( digits.toString() );
    if ( negative ) {
      integer = integer.negate();
    }
    return new BigDecimal( integer, field.getScale() );
  }

  private IllegalArgumentException invalidValue( CobolCopybookParser.Field field, String reason ) {
    return new IllegalArgumentException( "Invalid value for " + field.getGroupPath() + "_" + field.getName()
      + ": " + reason );
  }
}