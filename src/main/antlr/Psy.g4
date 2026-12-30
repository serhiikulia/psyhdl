grammar Psy;
file: 'module' ID '{' decl+ ('continuous' '{' equation+ '}')? connection* trigger* handler* '}'
      'experiment' ID '{' change* 'run' duration 'step' duration ';' '}' EOF;
connection: source=ID arrow=('->'|'-|') target=ID 'weight' (value | parameter=ID) ';';
trigger: ('when' ID 'crosses' direction=('above'|'below') value | 'after' duration)
         '{' 'emit' eventName=ID ';' '}';
handler: 'on' ID '{' action+ '}';
action: ID '+=' expr ';';
decl: (kind=('state'|'parameter') ID '=' value | kind='input' 'signal' ID) ';';
value: '-'? NUM;
equation: 'd' '(' ID ')' '/' 'dt' '=' expr ';';
expr: '-' expr
    | '(' expr ')'
    | NUM
    | ID
    | expr op=('*'|'/') expr
    | expr op=('+'|'-') expr;
change: 'at' duration ID '=' value ';';
duration: NUM unit=('s'|'ms');
ID: [a-zA-Z_][a-zA-Z_0-9]*;
NUM: [0-9]+ ('.' [0-9]+)?;
COMMENT: '//' ~[\r\n]* -> skip;
WS: [ \t\r\n]+ -> skip;
