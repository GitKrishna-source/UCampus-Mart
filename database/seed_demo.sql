-- UCampus Mart Demo / Presentation Seed Script
-- Resets marketplace tables cleanly and populates realistic campus data across all tables.
-- Demo password for all 5 student accounts: 123456
-- Default admin password (only inserted if not already configured): admin123

USE ucampus_mart;

SET FOREIGN_KEY_CHECKS = 0;
DELETE FROM reviews;
DELETE FROM offers;
DELETE FROM listings;
DELETE FROM users;
SET FOREIGN_KEY_CHECKS = 1;

INSERT IGNORE INTO admin_settings (id, password_hash, password_salt)
VALUES (1, 'hhnn69Of8wsGt6HoE9UO28qrzOE8w60euvsbqRb5bbo=', 'kbnaigKF/rAmRNKdPDUf1w==');

INSERT INTO users (handle, full_name, email, password_hash, password_salt, role) VALUES
('rahul12', 'Rahul Sharma', 'rahul@campus.edu', 'BS6uQ0QMQ3mY8mRvbDblYF2Y6PEEL0qbXk2vVKXLWHc=', '1kBrCi+Y8aRsqJfriOt0XQ==', 'STUDENT'),
('anita99', 'Anita Verma',  'anita@campus.edu', 'Wl9O2u02tXtzItew2hJ/R2+w6hYraB8qcMQ+TVW7AM0=', '4AyWdV515521+34Kki9NNQ==', 'STUDENT'),
('arjun_k', 'Arjun Kapoor', 'arjun@campus.edu', 'hnSTHFBtPUHBhT/oZxoJ6qsKwKKJ3YtfmAzEVGnl+Dg=', 'hlx5lkFTvgb9gr5UkLbWaA==', 'STUDENT'),
('priya_m', 'Priya Mehta',  'priya@campus.edu', '/P6BehcrkuIv6xAXQQsj+RTMgt3swFp1QR+miKH/DMs=', 'Lq/2WEFJZFJes92i4BlXrA==', 'STUDENT'),
('kabir07', 'Kabir Singh',  'kabir@campus.edu', '+OjU2GYbEYBY34JEp4rarkHMMoc6i5qLIqezyFAI6oY=', 'TNEywJslMWC0ezoeSHw3/w==', 'STUDENT');

INSERT INTO listings (id, owner, title, category, item_condition, age_months, mode, price, status) VALUES
(1,  'rahul12', 'Electric Kettle',           'Appliances',  'Good',     12, 'SALE',     '450.00',  'SOLD'),
(2,  'arjun_k', 'Casio Scientific Calculator','Electronics', 'Like New',  8, 'SALE',     '650.00',  'SOLD'),
(3,  'kabir07', 'Ergonomic Study Chair',     'Furniture',   'Good',     18, 'SALE',     '1800.00', 'SOLD'),
(4,  'priya_m', 'DSA & Algorithms Bundle',   'Books',       'Like New', 10, 'BOTH',     '500.00',  'SOLD'),
(5,  'rahul12', 'Philips Induction Cooktop', 'Appliances',  'Good',     14, 'SALE',     '1400.00', 'SOLD'),
(6,  'kabir07', 'Yonex Badminton Racket',    'Sports',      'Like New',  9, 'EXCHANGE', NULL,      'EXCHANGED'),
(7,  'rahul12', 'Java Complete Reference',   'Books',       'Good',     11, 'BOTH',     '400.00',  'EXCHANGED'),
(8,  'anita99', 'Old Room Heater',           'Appliances',  'Fair',     22, 'SALE',     '350.00',  'REMOVED'),
(9,  'rahul12', 'LED Study Lamp',            'Electronics', 'Like New',  7, 'BOTH',     '380.00',  'AVAILABLE'),
(10, 'arjun_k', 'Laptop Cooling Pad',        'Electronics', 'Good',     13, 'SALE',     '550.00',  'AVAILABLE'),
(11, 'anita99', 'Mini Iron Press',           'Appliances',  'Good',     16, 'BOTH',     '420.00',  'AVAILABLE'),
(12, 'priya_m', 'GATE & Placement Prep Books','Books',      'Like New',  6, 'SALE',     '600.00',  'AVAILABLE'),
(13, 'kabir07', 'Foldable Laundry Basket',   'Furniture',   'Good',     12, 'EXCHANGE', NULL,      'AVAILABLE'),
(14, 'arjun_k', 'Wireless Mouse & Desk Mat', 'Electronics', 'Like New',  9, 'BOTH',     '499.00',  'AVAILABLE');

INSERT INTO offers (id, requester, target_id, offered_id, status) VALUES
(1,  'kabir07', 1,  NULL, 'DECLINED'),
(2,  'anita99', 1,  NULL, 'ACCEPTED'),
(3,  'priya_m', 2,  NULL, 'ACCEPTED'),
(4,  'rahul12', 3,  NULL, 'ACCEPTED'),
(5,  'anita99', 4,  NULL, 'ACCEPTED'),
(6,  'arjun_k', 4,  14,   'ITEM_UNAVAILABLE'),
(7,  'kabir07', 5,  NULL, 'ACCEPTED'),
(8,  'rahul12', 6,  7,    'ACCEPTED'),
(9,  'priya_m', 9,  NULL, 'PENDING'),
(10, 'kabir07', 11, 13,   'PENDING');

INSERT INTO reviews (id, offer_id, reviewer, reviewee, rating, comment) VALUES
(1, 2, 'anita99', 'rahul12', 5, 'Super clean kettle, heats water fast!'),
(2, 2, 'rahul12', 'anita99', 5, 'On-time pickup at the hostel gate.'),
(3, 3, 'priya_m', 'arjun_k', 5, 'Calculator is in brand-new condition.'),
(4, 3, 'arjun_k', 'priya_m', 4, 'Quick payment and polite buyer.'),
(5, 4, 'rahul12', 'kabir07', 4, 'Sturdy chair, very comfortable for long study.'),
(6, 5, 'anita99', 'priya_m', 5, 'All DSA books intact with helpful notes!'),
(7, 7, 'kabir07', 'rahul12', 5, 'Cooktop works great, fair campus price.'),
(8, 8, 'rahul12', 'kabir07', 5, 'Fair swap, badminton racket strings are tight.'),
(9, 8, 'kabir07', 'rahul12', 4, 'Great book exchange, smooth deal!');
