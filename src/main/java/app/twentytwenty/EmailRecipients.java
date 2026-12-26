package app.twentytwenty;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import java.util.ArrayList;

/** Plain mailbox addresses only; display names, groups and empty list entries are not supported. */
public final class EmailRecipients {
    private EmailRecipients() {}

    public static String normalize(String value, boolean required) {
        if (value != null && (value.length() > 200 || value.chars().anyMatch(Character::isISOControl)))
            throw new IllegalArgumentException("Use at most 200 characters and no control characters");
        if (value == null || value.isBlank()) {
            if (required) throw new IllegalArgumentException("Enter at least one email address");
            return "";
        }
        var addresses = new ArrayList<String>();
        for (String entry : value.split(",", -1)) {
            String address = entry.trim();
            try {
                var parsed = new InternetAddress(address, true);
                parsed.validate();
                if (address.isEmpty() || parsed.isGroup() || parsed.getPersonal() != null
                        || !address.equals(parsed.getAddress())
                        || !address.matches("[^\\s@,;<>\"]+@(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+"
                                + "[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"))
                    throw new AddressException("Not a plain email address");
            } catch (AddressException exception) {
                throw new IllegalArgumentException("Enter a comma-separated list of email addresses with no empty entries");
            }
            addresses.add(address);
        }
        return String.join(",", addresses);
    }
}