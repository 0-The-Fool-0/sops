-- Две вымышленные записи для показа в отдельной учебной базе.
INSERT INTO roster (playerid, jersey, fname, sname, position, birthday, weight, height, birthcity, birthstate)
VALUES ('lab2-demo-g', 1, 'Анна', 'Соколова', 'G', DATE '1996-02-29', 65, 172, 'Минск', 'Минская'),
       ('lab2-demo-f', 9, 'Павел', 'Орлов', 'F', DATE '1988-06-12', 78, 184, 'Брест', 'Брестская')
ON CONFLICT (playerid) DO NOTHING;
